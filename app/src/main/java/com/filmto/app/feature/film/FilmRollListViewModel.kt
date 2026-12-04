package com.filmto.app.feature.film

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.usecase.ObserveFilmRollsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 胶卷列表页的状态持有者（D40）。
 *
 * 重试机制与首页一致：`retryTrigger` 变化时通过 [flatMapLatest] 重新订阅，
 * 旧订阅被自动取消，避免多次重试叠出多条并行收集。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FilmRollListViewModel(
    private val observeRolls: ObserveFilmRollsUseCase,
) : ViewModel() {

    private val retryTrigger = MutableStateFlow(0)

    private val _uiState = MutableStateFlow<FilmRollListUiState>(FilmRollListUiState.Loading)
    val uiState: StateFlow<FilmRollListUiState> = _uiState.asStateFlow()

    init {
        observe()
    }

    fun retry() {
        _uiState.value = FilmRollListUiState.Loading
        retryTrigger.value += 1
    }

    private fun observe() {
        viewModelScope.launch {
            try {
                retryTrigger
                    .flatMapLatest {
                        // 显式标注 Flow<FilmRollListUiState>：否则 map 会推断成 Content，
                        // catch 里的 Failed 就无法作为同流元素发出
                        val states: Flow<FilmRollListUiState> = observeRolls()
                            .map<List<FilmRollSummary>, FilmRollListUiState> { rolls ->
                                FilmRollListUiState.Content(rolls)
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
