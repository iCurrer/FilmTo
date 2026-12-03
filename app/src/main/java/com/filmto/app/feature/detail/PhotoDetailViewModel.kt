package com.filmto.app.feature.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.usecase.ObservePhotoDetailUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

/**
 * 照片详情页的状态持有者。
 *
 * **为什么用 `open(photoId)` 而不是把 photoId 塞进构造函数**：
 * 构造函数注入意味着路由层要给每张照片一个独立的 ViewModel key，而 `viewModel(key = ...)`
 * 创建的实例会一直挂在 Activity 的 ViewModelStore 里直到进程结束。用户浏览 50 张照片，
 * 就留下 50 个实例、每个都持有一条 Room invalidation 观察——这是实打实的泄漏。
 * 改成单实例 + 内部切换 id，观测流由 `flatMapLatest` 取消重建，切走即停。
 *
 * 同理，**没有一次性副作用**：详情页目前只读，不存在"发生过就不该重复"的动作。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoDetailViewModel(
    private val observeDetail: ObservePhotoDetailUseCase,
) : ViewModel() {

    private val photoId = MutableStateFlow<Long?>(null)
    private val retryTrigger = MutableStateFlow(0)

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

    companion object {
        private const val TAG = "PhotoDetailViewModel"
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PhotoDetailViewModel(observeDetail = container.observePhotoDetailUseCase)
            }
        }
    }
}
