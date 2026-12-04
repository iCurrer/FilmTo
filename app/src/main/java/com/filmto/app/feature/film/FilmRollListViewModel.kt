package com.filmto.app.feature.film

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.RollListFilter
import com.filmto.app.domain.model.countFilmRolls
import com.filmto.app.domain.model.filmRollsMatching
import com.filmto.app.domain.usecase.ObserveFilmRollsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/**
 * 胶卷库的状态持有者（D40 建立，D43 加入筛选）。
 *
 * ## 筛选状态为什么放在这里而不是页面里
 *
 * 进详情页再返回时，本页会离开组合、由 `SaveableStateHolder` 重建。放 `rememberSaveable`
 * 能活下来，放 `remember` 会丢；而 ViewModel 的实例挂在 Activity 的 `ViewModelStore` 上，
 * 既不随页面离开组合而销毁，也不需要任何 saveable 仪式。用户切到别的 tab 再回来，
 * 看到的还是他上次选的那一栏。
 *
 * ## 两条流合成一份状态
 *
 * 卷列表（Room 的 Flow）与所选桶（用户点击）必须同时到达：分开存会出现
 * "筛选条已经跳到「已冲洗」、列表还是全部"的一帧。用 `combine` 一次算完，
 * 顺便在这一层做过滤与计数——它们都是纯函数（`filmRollsMatching` / `countFilmRolls`），
 * 由 `FilmRollFilterTest` 覆盖。
 *
 * 重试机制与首页一致：`retryTrigger` 变化时通过 [flatMapLatest] 重新订阅，
 * 旧订阅被自动取消，避免多次重试叠出多条并行收集。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FilmRollListViewModel(
    private val observeRolls: ObserveFilmRollsUseCase,
) : ViewModel() {

    private val retryTrigger = MutableStateFlow(0)

    /** 当前选中的桶。默认「全部」：用户第一次进胶卷库应该看到所有卷，而不是某一栏。 */
    private val filter = MutableStateFlow(RollListFilter.ALL)

    private val _uiState = MutableStateFlow<FilmRollListUiState>(FilmRollListUiState.Loading)
    val uiState: StateFlow<FilmRollListUiState> = _uiState.asStateFlow()

    init {
        observe()
    }

    fun retry() {
        _uiState.value = FilmRollListUiState.Loading
        retryTrigger.value += 1
    }

    /**
     * 切换筛选桶。
     *
     * 不碰 `retryTrigger`：筛选不重新订阅数据库，只是同一份数据换个过滤条件。
     * 走 `flatMapLatest` 重订阅会让每次点 chip 都多一次全表查询，而且列表会闪回 Loading。
     */
    fun selectFilter(value: RollListFilter) {
        filter.value = value
    }

    private fun observe() {
        viewModelScope.launch {
            try {
                retryTrigger
                    .flatMapLatest {
                        // 显式标注 Flow<FilmRollListUiState>：否则 combine 会推断成 Content，
                        // catch 里的 Failed 就无法作为同流元素发出
                        val states: Flow<FilmRollListUiState> = combine(
                            observeRolls(),
                            filter,
                        ) { rolls, selected ->
                            FilmRollListUiState.Content(
                                // 计数用全量、列表用过滤后的：三个数字是"这一桶有多少"，
                                // 不是"当前列表里有多少"
                                rolls = filmRollsMatching(rolls, selected),
                                counts = countFilmRolls(rolls),
                                filter = selected,
                            ) as FilmRollListUiState
                        }
                        states.catch { throwable ->
                            Log.e(TAG, "胶卷列表数据流中断", throwable)
                            emit(FilmRollListUiState.Failed)
                        }
                    }
                    .collect { _uiState.value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }

    companion object {
        private const val TAG = "FilmRollListViewModel"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                FilmRollListViewModel(observeRolls = container.observeFilmRollsUseCase)
            }
        }
    }
}
