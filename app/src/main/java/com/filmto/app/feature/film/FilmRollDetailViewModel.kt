package com.filmto.app.feature.film

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.usecase.ObserveFilmRollDetailUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 胶卷详情页的三种状态。
 *
 * [Missing] 是**独立状态**而不是 `Content(null)`：一卷被删掉之后（比如在另一台
 * 设备上、或者刚删完回来），页面要说"这一卷不存在"，而不是把封面画成空白、
 * 帧网格画成 0 格——后者看起来像"这卷刚建好还没拍"。
 */
sealed interface FilmRollDetailUiState {

    data object Loading : FilmRollDetailUiState

    data object Missing : FilmRollDetailUiState

    data class Content(val detail: FilmRollDetail) : FilmRollDetailUiState
}

/**
 * 胶卷详情（D42）。
 *
 * ## 单实例 + `open(rollId)`
 *
 * 与照片详情页同一个模式（D21）：不为每一卷创建独立 ViewModel。
 * `viewModel(key = ...)` 会为每次进入留一个实例，连看五卷就有五个常驻对象。
 *
 * ## 为什么用 `flatMapLatest` 而不是 `combine`
 *
 * 详情是"一个 id 对应一条流"。用 `combine(idFlow, detailFlow)` 在切卷的瞬间
 * 会出现「新 id + 旧详情」的一帧，界面上表现为**先闪一下上一卷的封面**再换过来。
 * `flatMapLatest` 在 id 变化时取消上一条订阅，不会产生这种错配。
 */
class FilmRollDetailViewModel(
    private val observeDetail: ObserveFilmRollDetailUseCase,
) : ViewModel() {

    private val rollId = MutableStateFlow<Long?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<FilmRollDetailUiState> = rollId
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(FilmRollDetailUiState.Loading)
            } else {
                observeDetail(id).map { detail ->
                    if (detail == null) FilmRollDetailUiState.Missing
                    else FilmRollDetailUiState.Content(detail)
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = FilmRollDetailUiState.Loading,
        )

    fun open(id: Long) {
        rollId.value = id
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                FilmRollDetailViewModel(
                    observeDetail = container.observeFilmRollDetailUseCase,
                )
            }
        }
    }
}
