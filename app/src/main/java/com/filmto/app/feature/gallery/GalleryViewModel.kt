package com.filmto.app.feature.gallery

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 图库页状态持有者。
 *
 * 职责边界（详见 docs/ARCHITECTURE.md §3.1）：
 * - 唯一职责是把领域数据翻译成 [GalleryUiState]，并处理 [GalleryEvent]；
 * - 不持有 Context、不直接读 MediaStore / 数据库，数据一律经构造器注入的 Repository 获取；
 * - 页面级异步工作只能使用 viewModelScope。
 *
 * 当前无数据依赖，因此不需要自定义 Factory。接入数据层后的形态：
 * ```
 * class GalleryViewModel(private val repository: FilmRepository) : ViewModel() {
 *     companion object {
 *         fun factory(container: AppContainer) = viewModelFactory {
 *             initializer { GalleryViewModel(container.filmRepository) }
 *         }
 *     }
 * }
 * ```
 */
class GalleryViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<GalleryUiState>(GalleryUiState.Loading)

    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    init {
        loadBaseline()
    }

    fun onEvent(event: GalleryEvent) {
        when (event) {
            GalleryEvent.Refresh -> loadBaseline()
        }
    }

    /**
     * 基线阶段无数据源，直接落到空态。
     * TODO(策划书): 替换为 `viewModelScope.launch { repository.observe... }`。
     */
    private fun loadBaseline() {
        _uiState.value = GalleryUiState.Empty
    }
}
