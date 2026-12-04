package com.filmto.app.feature.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.usecase.DeletePhotoUseCase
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
    private val deletePhotoUseCase: DeletePhotoUseCase,
) : ViewModel() {

    private val photoId = MutableStateFlow<Long?>(null)
    private val retryTrigger = MutableStateFlow(0)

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
                        // 换照片或重试时先回到 Loading：否则会先闪一下上一张照片的数据
                        .onStart { emit(PhotoDetailUiState.Loading) }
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

    /** 由路由层在进入页面时调用；重复传入同一 id 不会重订阅。 */
    fun open(photoId: Long) {
        if (this.photoId.value != photoId) {
            this.photoId.value = photoId
        }
    }

    /** 仅对 [PhotoDetailUiState.Failed] 有意义；`NotFound` 没有可重试的东西。 */
    fun onRetry() {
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
                    deletePhotoUseCase = container.deletePhotoUseCase,
                )
            }
        }
    }
}
