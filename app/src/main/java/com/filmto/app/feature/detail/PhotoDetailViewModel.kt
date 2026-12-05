package com.filmto.app.feature.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.Filmstrip
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.buildFilmstrip
import com.filmto.app.domain.usecase.DeletePhotoUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollDetailUseCase
import com.filmto.app.domain.usecase.ObservePhotoDetailUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 照片详情页的状态持有者。
 *
 * **为什么用 `open(photoId)` 而不是把 photoId 塞进构造函数**：
 * 构造函数注入意味着路由层要给每张照片一个独立的 ViewModel key，而 `viewModel(key = ...)`
 * 创建的实例会一直挂在 Activity 的 ViewModelStore 里直到进程结束。用户浏览 50 张照片，
 * 就留下 50 个实例、每个都持有一条 Room invalidation 观察——这是实打实的泄漏。
 * 改成单实例 + 内部切换 id，观测流由 `flatMapLatest` 取消重建，切走即停。
 *
 * **删除是唯一的写操作**（D38），其结果走 [effects] 而不是塞进 UiState：
 * "删掉了"这件事只发生一次，放进状态会让旋屏重放成"又删了一次"或"又返回了一次"。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoDetailViewModel(
    private val observeDetail: ObservePhotoDetailUseCase,
    private val observeRollDetail: ObserveFilmRollDetailUseCase,
    private val deletePhotoUseCase: DeletePhotoUseCase,
) : ViewModel() {

    private val photoId = MutableStateFlow<Long?>(null)
    private val retryTrigger = MutableStateFlow(0)

    // 帧条切换照片（D61）：新照片读出来之前是否保留当前 Content。
    // 从首页/胶卷/搜索进入新详情会话时必须为 false——否则会先闪一下上一张照片。
    private val keepContentOnNextLoad = MutableStateFlow(false)
    private val lastContent = MutableStateFlow<PhotoDetail?>(null)

    private val _isDeleting = MutableStateFlow(false)

    /** 删除进行中。界面据此禁用入口并换成进度圈，避免同一张照片被连点删两次。 */
    val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

    // extraBufferCapacity = 1：页面短暂离开组合（如切后台再回来）时不让 emit 挂起。
    // 删除结果不能丢——丢了就停在"什么都没有"的页面上，用户不知道删成功没有
    private val _effects = MutableSharedFlow<PhotoDetailEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<PhotoDetailEffect> = _effects.asSharedFlow()

    val uiState: StateFlow<PhotoDetailUiState> =
        combine(photoId, retryTrigger) { id, retryCount -> id to retryCount }
            .flatMapLatest { (id, _) ->
                if (id == null) {
                    flowOf<PhotoDetailUiState>(PhotoDetailUiState.Loading)
                } else {
                    // 显式标注类型：否则 map 只推断出 Content 与 NotFound，
                    // catch 里发出的 Failed 与该流类型不一致
                    val states: Flow<PhotoDetailUiState> = observeDetail(id).map { detail ->
                        if (detail == null) {
                            PhotoDetailUiState.NotFound
                        } else {
                            PhotoDetailUiState.Content(detail)
                        }
                    }
                    states
                        // 记住最近一次真正读到的内容，供帧条切换时兜底
                        .onEach { state ->
                            if (state is PhotoDetailUiState.Content) {
                                lastContent.value = state.detail
                            }
                        }
                        // 换照片时的 Loading 分两种：
                        // - 帧条切换：先保留上一张 Content，新图到达后原地替换，避免整页闪一下；
                        // - 新详情会话 / 重试：仍然先回 Loading，否则会先闪一下上一张照片。
                        .onStart {
                            val keep = keepContentOnNextLoad.value
                            keepContentOnNextLoad.value = false
                            val retained = lastContent.value
                            emit(
                                if (keep && retained != null) {
                                    PhotoDetailUiState.Content(retained)
                                } else {
                                    PhotoDetailUiState.Loading
                                },
                            )
                        }
                        .catch { throwable ->
                            Log.e(TAG, "照片详情读取失败：$id", throwable)
                            emit(PhotoDetailUiState.Failed)
                        }
                }
            }
            // WhileSubscribed：页面离开组合 5 秒后停止收集，Room 观察随之释放。
            // 用 Eagerly 会让详情页在后台一直订阅，等于把上面省下来的泄漏又还回去
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = PhotoDetailUiState.Loading,
            )

    /**
     * 底部的同卷帧条（D61）。
     *
     * ## 为什么不从 [uiState] 派生
     *
     * [uiState] 在切换照片时会先发 `Loading`；从它派生的话，帧条会被重置为 null，
     * 等新详情回来才重新查卷。这里单独观察 `photoId → rollId`，`stateIn` 会保留
     * 上一次的卷数据：页面恢复成 Content 时条已经能画出来，再更新高亮位置。
     *
     * ## 为什么多发一次详情查询
     *
     * 需要当前照片的 `rollId` 才能订阅那一卷的帧。多一次单行 Room 查询换来的是
     * 切照片时帧条不经历"空 → 有"的第二段加载；这条查询也受 `WhileSubscribed` 控制，
     * 页面离开即释放。
     *
     * null = 没有可翻的邻帧（没有挂卷 / 当前照片不在帧上 / 整卷只有这一张）。
     */
    val filmstrip: StateFlow<Filmstrip?> = photoId
        .flatMapLatest { id ->
            if (id == null) {
                flowOf<Filmstrip?>(null)
            } else {
                observeDetail(id)
                    .map { detail -> detail?.rollId }
                    .distinctUntilChanged()
                    .flatMapLatest { rollId ->
                        if (rollId == null) {
                            flowOf<Filmstrip?>(null)
                        } else {
                            observeRollDetail(rollId).map { roll ->
                                roll?.let { buildFilmstrip(it.frames, id) }
                            }
                        }
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    /**
     * 由路由层调用；重复传入同一 id 不会重订阅。
     *
     * @param keepContent 帧条在同一卷内切换照片时为 true：新照片读出来之前保留
     *   当前 Content，避免整页 Loading 闪一下。从首页 / 胶卷详情 / 搜索进入新的
     *   详情会话时必须为 false，否则会先看到上一张照片。
     */
    fun open(photoId: Long, keepContent: Boolean = false) {
        if (this.photoId.value == photoId) return
        keepContentOnNextLoad.value = keepContent
        this.photoId.value = photoId
    }

    /** 仅对 [PhotoDetailUiState.Failed] 有意义；`NotFound` 没有可重试的东西。 */
    fun onRetry() {
        keepContentOnNextLoad.value = false
        retryTrigger.value += 1
    }

    /**
     * 删除当前照片。
     *
     * 三重保护，缺一个都会出问题：
     * 1. `photoId == null` 时直接返回——路由还没打开就收到点击（极短窗口）；
     * 2. `_isDeleting` 已在执行中则丢弃——双击会在第二次时拿到"记录不存在"，
     *    用户会看到一条莫名其妙的失败提示；
     * 3. `CancellationException` 原样抛出——页面销毁导致的取消不是"删除失败"，
     *    吞掉它会让已成功删除的操作在日志里变成错误。
     */
    fun deletePhoto(deleteOriginalFile: Boolean) {
        val id = photoId.value ?: return
        if (_isDeleting.value) return

        viewModelScope.launch {
            _isDeleting.value = true
            try {
                when (deletePhotoUseCase(id, deleteOriginalFile)) {
                    FileDeletionOutcome.FAILED -> _effects.emit(PhotoDetailEffect.FileCleanupFailed)
                    FileDeletionOutcome.DELETED,
                    FileDeletionOutcome.NOT_REQUESTED,
                    -> _effects.emit(PhotoDetailEffect.Deleted)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "删除照片失败：$id", error)
                _effects.emit(PhotoDetailEffect.DeleteFailed)
            } finally {
                _isDeleting.value = false
            }
        }
    }

    companion object {
        private const val TAG = "PhotoDetailViewModel"
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PhotoDetailViewModel(
                    observeDetail = container.observePhotoDetailUseCase,
                    observeRollDetail = container.observeFilmRollDetailUseCase,
                    deletePhotoUseCase = container.deletePhotoUseCase,
                )
            }
        }
    }
}
