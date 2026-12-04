package com.filmto.app.feature.edit

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfileDraft
import com.filmto.app.domain.model.PhotoProfileUpdateResult
import com.filmto.app.domain.usecase.ObserveFilmRollsUseCase
import com.filmto.app.domain.usecase.ObservePhotoDetailUseCase
import com.filmto.app.domain.usecase.UpdatePhotoProfileUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 编辑页的状态持有者。
 *
 * ## 为什么用 `first()` 取一次快照，而不是持续观察 Flow
 *
 * 详情页需要实时跟随（被别处删掉要立刻切到「已不存在」），编辑页正相反：
 * 如果表单持续跟着 Room 的 Flow 更新，用户正在输入的标题会在下一次发射时
 * 被数据库里的旧值覆盖——**每敲一个字就丢一次输入**。
 *
 * 所以打开时取一次快照填表单，之后表单就是唯一事实来源，直到用户保存。
 * 记录在编辑期间被删的情况由保存时的 `NotFound` 兜住，不需要实时监听。
 *
 * ## 但下拉数据必须持续跟随（D40）
 *
 * 胶卷列表与帧列表是"可选项来源"，不是"正在编辑的值"。它们跟随数据库变化没有副作用：
 * 用户刚在胶卷页建了一卷，回到这里下拉里就该有它，而不是要退出去重进一次。
 * 所以这两个走独立的流，与表单彻底分开。
 *
 * ## `open` / `leave` 的配对
 *
 * `open(photoId)` 在 photoId 未变时**直接返回**，这是为了让旋屏保留用户输入：
 * 重建后 `LaunchedEffect(photoId)` 会重新执行，若无条件重载，转到横屏就等于
 * 清空刚填的两百字备注。
 *
 * 但这也意味着"从详情页再次进入编辑"会看到上次的残留表单。所以离开页面必须调
 * [leave] 把 `openedPhotoId` 和状态一起清掉（保存成功、放弃返回两条路径都要调）。
 */
class PhotoEditViewModel(
    private val observeDetail: ObservePhotoDetailUseCase,
    private val observeRollsUseCase: ObserveFilmRollsUseCase,
    private val updateProfileUseCase: UpdatePhotoProfileUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow<PhotoEditUiState>(PhotoEditUiState.Loading)
    val uiState: StateFlow<PhotoEditUiState> = _uiState.asStateFlow()

    private val _isSaving = MutableStateFlow(false)

    /** 保存进行中。界面据此禁用保存按钮并换进度圈，避免连点写两次。 */
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _effects = MutableSharedFlow<PhotoEditEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<PhotoEditEffect> = _effects.asSharedFlow()

    /** 可选胶卷。持续跟随数据库：刚建好的卷要能立刻出现在下拉里。 */
    private val _rolls = MutableStateFlow<List<PhotoEditRollOption>>(emptyList())

    /** 当前所选卷的帧。随 `form.filmRollId` 变化，旧订阅由 [framesJob] 取消。 */
    private val _frames = MutableStateFlow<List<FrameOption>>(emptyList())

    val options: StateFlow<PhotoEditOptions> =
        combine(_rolls, _frames) { rolls, frames -> PhotoEditOptions(rolls, frames) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = PhotoEditOptions.Empty,
            )

    /** 当前已打开的档案 id。null 表示页面已离开，下次 [open] 必须重新加载。 */
    private var openedPhotoId: Long? = null

    /** 帧列表的订阅。换卷时先取消它，否则会同时收到两卷的帧。 */
    private var framesJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                observeRollsUseCase().collect { summaries ->
                    _rolls.value = summaries.map { summary ->
                        PhotoEditRollOption(
                            id = summary.id,
                            label = summary.displayName,
                            detail = "${summary.format} · ISO ${summary.iso}",
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // 卷列表读失败不该让编辑页整体失败：五个文本字段仍然可以编辑，
                // 只是下拉里暂时没有选项
                Log.e(TAG, "读取胶卷列表失败", error)
            }
        }
    }

    /** 由路由层在进入页面时调用。同一 id 重复调用不会打断正在编辑的内容（旋屏场景）。 */
    fun open(photoId: Long) {
        if (openedPhotoId == photoId) return
        openedPhotoId = photoId

        viewModelScope.launch {
            _uiState.value = PhotoEditUiState.Loading
            try {
                val detail = observeDetail(photoId).first()
                _uiState.value = if (detail == null) {
                    PhotoEditUiState.NotFound
                } else {
                    val form = detail.toForm()
                    // 先刷新帧列表再发布状态：否则界面会短暂出现「已选第 12 帧
                    // 但下拉是空的」这种自相矛盾的画面
                    refreshFrames(form.filmRollId)
                    PhotoEditUiState.Content(
                        photoId = photoId,
                        form = form,
                        // 单独存一份：之后 form 变了才判断得出"改没改"
                        baseline = form,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "读取待编辑档案失败：$photoId", error)
                _uiState.value = PhotoEditUiState.Failed
            }
        }
    }

    /**
     * 离开页面时清理。
     *
     * 必须与 [open] 配对调用，否则第二次进入会看到上次的残留表单。
     * 不清 [effects]：保存结果要在离开的瞬间还能送达路由层。
     */
    fun leave() {
        openedPhotoId = null
        _uiState.value = PhotoEditUiState.Loading
        refreshFrames(null)
    }

    /**
     * 重新读取。仅对 [PhotoEditUiState.Failed] 有意义。
     *
     * **不能直接调 [open]**：它对同一 photoId 会短路返回（旋屏保护），
     * 于是「重试」按下去毫无反应。这里先清掉 id 再重新加载。
     */
    fun retry() {
        val id = openedPhotoId ?: return
        openedPhotoId = null
        open(id)
    }

    fun onTitleChange(value: String) = updateForm { it.copy(title = value) }

    fun onNoteChange(value: String) = updateForm { it.copy(note = value) }

    fun onLocationChange(value: String) = updateForm { it.copy(locationText = value) }

    fun onShotAtChange(value: Long?) = updateForm { it.copy(shotAt = value) }

    fun onDevelopedAtChange(value: Long?) = updateForm { it.copy(developedAt = value) }

    /**
     * 换卷（D40）。
     *
     * **必须同时清空帧号**：第 30 帧在 A 卷存在、在 B 卷可能只有 24 帧。
     * 不清的话保存时会被 `FRAME_NOT_IN_ROLL` 拦下，用户看到"帧号不属于该卷"
     * 却想不起自己只是换了卷——把一个本可以在界面层避免的错误留给用户处理。
     */
    fun onRollSelected(rollId: Long?) {
        updateForm { it.copy(filmRollId = rollId, frameNo = null) }
        refreshFrames(rollId)
    }

    fun onFrameSelected(frameNo: Int?) = updateForm { it.copy(frameNo = frameNo) }

    /** 丢弃全部未保存修改，回到打开时的值。清空日期也走这里。 */
    fun onRevert() {
        val current = _uiState.value as? PhotoEditUiState.Content ?: return
        _uiState.value = current.copy(form = current.baseline)
        refreshFrames(current.baseline.filmRollId)
    }

    /**
     * 保存。
     *
     * 归一化与校验全在 UseCase 里，这里只搬运与分发结果——
     * 页面和 ViewModel 都不重复实现"空串算不算填了"这类规则。
     */
    fun save() {
        val current = _uiState.value as? PhotoEditUiState.Content ?: return
        if (_isSaving.value) return

        viewModelScope.launch {
            _isSaving.value = true
            try {
                val result = updateProfileUseCase(
                    photoId = current.photoId,
                    draft = current.form.toDraft(),
                )
                when (result) {
                    PhotoProfileUpdateResult.Saved -> _effects.emit(PhotoEditEffect.Saved)
                    is PhotoProfileUpdateResult.Invalid ->
                        _effects.emit(PhotoEditEffect.Invalid(result.error))
                    PhotoProfileUpdateResult.NotFound -> _effects.emit(PhotoEditEffect.PhotoGone)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "保存档案失败：${current.photoId}", error)
                _effects.emit(PhotoEditEffect.SaveFailed)
            } finally {
                _isSaving.value = false
            }
        }
    }

    /**
     * 订阅某一卷的帧。
     *
     * 先取消旧订阅再起新的：不加这一步，快速连换两次卷会让三份订阅同时存活，
     * 后返回的那份（可能是旧卷的）会覆盖 `_frames`，下拉里出现另一卷的帧号。
     */
    private fun refreshFrames(rollId: Long?) {
        framesJob?.cancel()
        if (rollId == null) {
            _frames.value = emptyList()
            return
        }
        framesJob = viewModelScope.launch {
            try {
                observeRollsUseCase.frameOptions(rollId).collect { _frames.value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "读取帧列表失败：$rollId", error)
                _frames.value = emptyList()
            }
        }
    }

    private inline fun updateForm(transform: (PhotoEditForm) -> PhotoEditForm) {
        val current = _uiState.value as? PhotoEditUiState.Content ?: return
        _uiState.value = current.copy(form = transform(current.form))
    }

    private fun PhotoDetail.toForm(): PhotoEditForm = PhotoEditForm(
        title = title.orEmpty(),
        note = note.orEmpty(),
        shotAt = shotAt,
        developedAt = developedAt,
        locationText = locationText.orEmpty(),
        filmRollId = rollId,
        frameNo = frameNo,
    )

    private fun PhotoEditForm.toDraft(): PhotoProfileDraft = PhotoProfileDraft(
        title = title,
        note = note,
        shotAt = shotAt,
        developedAt = developedAt,
        locationText = locationText,
        filmRollId = filmRollId,
        frameNo = frameNo,
    )

    companion object {
        private const val TAG = "PhotoEditViewModel"

        /** 无订阅者后保留多久再停。旋屏重建会短暂失去订阅，设 0 会让帧列表重新查一次。 */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PhotoEditViewModel(
                    observeDetail = container.observePhotoDetailUseCase,
                    observeRollsUseCase = container.observeFilmRollsUseCase,
                    updateProfileUseCase = container.updatePhotoProfileUseCase,
                )
            }
        }
    }
}
