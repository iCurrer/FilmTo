package com.filmto.app.feature.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.R
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.repository.SettingsRepository
import com.filmto.app.domain.usecase.ImportPhotosUseCase
import com.filmto.app.domain.usecase.ObserveHomeFeedUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * 首页状态持有者。
 *
 * 职责边界（ARCHITECTURE §3.1）：把领域数据翻译成 [HomeUiState]，处理 [HomeEvent]；
 * 不持有 Context、不碰 Room，页面级异步只用 viewModelScope。
 *
 * 重试机制：`retryTrigger` 变化时通过 [flatMapLatest] 重新订阅数据流，
 * 旧订阅会被自动取消，避免多次重试叠出多条并行收集。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val observeHomeFeed: ObserveHomeFeedUseCase,
    private val importPhotos: ImportPhotosUseCase,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val retryTrigger = MutableStateFlow(0)

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        observeFeed()
    }

    fun onEvent(event: HomeEvent) {
        when (event) {
            HomeEvent.SearchClick -> notifyPending()

            HomeEvent.RetryClick -> {
                _uiState.value = HomeUiState.Loading
                retryTrigger.value += 1
            }

            is HomeEvent.ImportUris -> handleImport(event.uris)

            // 卡片点击不经过 ViewModel：导航是宿主（FilmtoApp）的职责，ViewModel 不持有路由知识。
            // 胶卷页、更多页尚未接入，这里明确提示而不是静默无响应：
            // 点了没反应会被当成 bug，说清楚"还没做"才是诚实的状态。
            is HomeEvent.TabSelect -> if (event.tab != HomeTab.HOME) notifyPending()
        }
    }

    private fun observeFeed() {
        viewModelScope.launch {
            retryTrigger
                .flatMapLatest {
                    // 排布方式是一条**独立**的流：用户在设置页切换时，
                    // 照片数据没有任何变化，不该因此重查一遍数据库
                    val modes = settings.layoutMode
                        .catch { emit(LayoutMode.DEFAULT) }

                    // 显式标注 Flow<HomeUiState>：否则 combine 会推断成 Content，
                    // catch 里的 Failed 就无法作为同流元素发出
                    val uiStates: Flow<HomeUiState> = combine(
                        observeHomeFeed(),
                        modes,
                    ) { feed, mode ->
                        HomeUiState.Content(
                            summary = feed.summary,
                            cards = feed.cards,
                            layoutMode = mode,
                        ) as HomeUiState
                    }
                    uiStates.catch { throwable ->
                        Log.e(TAG, "首页数据流中断", throwable)
                        emit(HomeUiState.Failed)
                    }
                }
                .collect { state -> _uiState.value = state }
        }
    }

    /**
     * 导入不需要手动刷新界面：数据库写入后，首页的统计与卡片流会自动重新发射。
     * 这里只负责把结果翻译成一句可读的提示。
     */
    private fun handleImport(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val result = importPhotos(uris)
            val effect = if (result.failedCount == 0 && result.duplicateCount == 0) {
                HomeEffect.ShowMessage(
                    messageRes = R.string.home_import_done,
                    args = listOf(result.importedCount),
                )
            } else {
                HomeEffect.ShowMessage(
                    messageRes = R.string.home_import_result,
                    args = listOf(result.importedCount, result.duplicateCount, result.failedCount),
                )
            }
            _effects.send(effect)
        }
    }

    private fun notifyPending() {
        _effects.trySend(HomeEffect.ShowMessage(R.string.common_feature_pending))
    }

    companion object {
        private const val TAG = "HomeViewModel"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    observeHomeFeed = container.observeHomeFeedUseCase,
                    importPhotos = container.importPhotosUseCase,
                    settings = container.settingsRepository,
                )
            }
        }
    }
}
