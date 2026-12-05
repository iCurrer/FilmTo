package com.filmto.app.feature.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.R
import com.filmto.app.core.di.AppContainer
import com.filmto.app.core.ui.component.messageArgs
import com.filmto.app.core.ui.component.messageRes
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.repository.SettingsRepository
import com.filmto.app.domain.usecase.AttachPhotosToRollUseCase
import com.filmto.app.domain.usecase.ImportPhotosUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollsUseCase
import com.filmto.app.domain.usecase.ObserveHomeFeedUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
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
    private val observeRolls: ObserveFilmRollsUseCase,
    private val attachPhotosToRoll: AttachPhotosToRollUseCase,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val retryTrigger = MutableStateFlow(0)

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /**
     * 归卷弹层（D56）与帧选择器同一个模式：独立状态流，不跟首页数据走。
     * 卷列表另走 [rollChoices]：弹层开着时数据刷新不该被弹层状态挡住。
     */
    private val _assignSheet = MutableStateFlow<AssignSheetUiState>(AssignSheetUiState.Hidden)
    val assignSheet: StateFlow<AssignSheetUiState> = _assignSheet.asStateFlow()

    /** 归卷弹层的可选卷。空表是正常状态：新用户一卷都还没建。 */
    val rollChoices: StateFlow<List<FilmRollSummary>> = observeRolls()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        observeFeed()
    }

    fun onEvent(event: HomeEvent) {
        when (event) {
            HomeEvent.RetryClick -> {
                _uiState.value = HomeUiState.Loading
                retryTrigger.value += 1
            }

            is HomeEvent.ImportUris -> handleImport(event.uris)

            // 卡片点击、搜索入口与底部 tab 切换都不经过 ViewModel：导航是宿主（FilmtoApp）的职责，
            // ViewModel 不持有路由知识。D43 起 Dock 由 shell 渲染，切 tab 连这一层都碰不到；
            // D49 起搜索也是二级页面，走 onOpenSearch 参数而不是事件。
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
     *
     * 有新照片入库时带「归卷」动作（D56）：冲扫回来的下一步就是把这批图
     * 归到某一卷，错过这一刻它们就沉进瀑布流里了。重复/失败不算新照片，
     * 不给动作——没有"这一批"可归。
     */
    private fun handleImport(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val result = importPhotos(uris)
            val effect: HomeEffect = if (result.importedPhotoIds.isNotEmpty()) {
                HomeEffect.PromptAssign(
                    messageRes = if (result.failedCount == 0 && result.duplicateCount == 0) {
                        R.string.home_import_done
                    } else {
                        R.string.home_import_result
                    },
                    args = if (result.failedCount == 0 && result.duplicateCount == 0) {
                        listOf(result.importedCount)
                    } else {
                        listOf(result.importedCount, result.duplicateCount, result.failedCount)
                    },
                    photoIds = result.importedPhotoIds,
                )
            } else if (result.failedCount == 0 && result.duplicateCount == 0) {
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

    /** 「归卷」动作被点：把这一批照片带到选择弹层上。 */
    fun openAssignSheet(photoIds: List<Long>) {
        if (photoIds.isEmpty()) return
        _assignSheet.value = AssignSheetUiState.Showing(photoIds)
    }

    fun dismissAssignSheet() {
        _assignSheet.value = AssignSheetUiState.Hidden
    }

    /**
     * 把弹层上的这批照片归入某一卷。
     *
     * 无论结果如何都关弹层：失败的下一步是"重试或换一卷"，
     * 让弹层留在原地会让人以为没点上。
     */
    fun assignToRoll(rollId: Long) {
        val showing = _assignSheet.value as? AssignSheetUiState.Showing ?: return
        _assignSheet.value = AssignSheetUiState.Hidden
        viewModelScope.launch {
            _effects.send(assignMessage(attachPhotosToRoll(showing.photoIds, rollId)))
        }
    }

    private fun assignMessage(result: BatchAttachResult): HomeEffect =
        HomeEffect.ShowMessage(
            messageRes = result.messageRes(),
            args = result.messageArgs(),
        )

    private fun notifyPending() {
        _effects.trySend(HomeEffect.ShowMessage(R.string.common_feature_pending))
    }

    companion object {
        private const val TAG = "HomeViewModel"

        /** 停止订阅后保持流活跃的毫秒数：旋屏/短暂切走时不必重查。 */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    observeHomeFeed = container.observeHomeFeedUseCase,
                    importPhotos = container.importPhotosUseCase,
                    observeRolls = container.observeFilmRollsUseCase,
                    attachPhotosToRoll = container.attachPhotosToRollUseCase,
                    settings = container.settingsRepository,
                )
            }
        }
    }
}
