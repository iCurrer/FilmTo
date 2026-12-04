package com.filmto.app.feature.film

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FilmRollDraft
import com.filmto.app.domain.model.RollCreationResult
import com.filmto.app.domain.usecase.CreateFilmRollUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 建卷页的状态持有者（D40）。
 *
 * ## 为什么表单直接用 `MutableStateFlow` 而不是 sealed UiState
 *
 * 这一页只有"在填"一种状态（没有 Loading / NotFound），表单本身就是全部状态。
 * 套一层 `data object Editing` 只会让每次输入都多一次 `as?` 强转。
 *
 * ## 离开必须 reset
 *
 * 建卷页的 ViewModel 是单实例（D21 的理由：`viewModel(key=...)` 会为每次进入
 * 留下一个实例），所以第二次进来会看到上次填了一半的表单。`leave()` 负责清空，
 * 与编辑页的 `open`/`leave` 配对是同一类问题。
 */
class RollCreateViewModel(
    private val createRoll: CreateFilmRollUseCase,
) : ViewModel() {

    private val _form = MutableStateFlow(RollCreateForm())
    val form: StateFlow<RollCreateForm> = _form.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)

    /** 提交中。界面据此禁用「创建」并换进度圈，避免连点建出两卷。 */
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _effects = MutableSharedFlow<RollCreateEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<RollCreateEffect> = _effects.asSharedFlow()

    fun onBrandChange(value: String) = update { it.copy(brand = value) }

    fun onModelChange(value: String) = update { it.copy(model = value) }

    fun onIsoChange(value: String) = update { it.copy(iso = value) }

    fun onFormatChange(value: String) = update { it.copy(format = value) }

    fun onFramesChange(value: String) = update { it.copy(nominalFrames = value) }

    fun onLoadedAtChange(value: Long?) = update { it.copy(loadedAt = value) }

    fun onNoteChange(value: String) = update { it.copy(note = value) }

    /** 离开页面时清空。不清的话下次进来会看到上一卷的残留输入。 */
    fun leave() {
        _form.value = RollCreateForm()
    }

    /**
     * 提交。
     *
     * 归一化与校验全在 `CreateFilmRollUseCase`，这里只搬运与分发——
     * 页面不重复实现"空串算不算填了""ISO 超没超范围"这类规则。
     */
    fun submit() {
        if (_isSubmitting.value) return
        val current = _form.value

        viewModelScope.launch {
            _isSubmitting.value = true
            try {
                when (val result = createRoll(current.toDraft())) {
                    is RollCreationResult.Created -> _effects.emit(
                        RollCreateEffect.Created(
                            rollId = result.rollId,
                            frameCount = result.frameCount,
                            reusedStock = result.reusedStock,
                        ),
                    )

                    is RollCreationResult.Invalid ->
                        _effects.emit(RollCreateEffect.Invalid(result.error))

                    is RollCreationResult.StockConflict -> _effects.emit(
                        RollCreateEffect.StockConflict(
                            modelName = current.model.trim(),
                            existingIso = result.existingIso,
                            existingFormat = result.existingFormat,
                        ),
                    )

                    RollCreationResult.Failed -> _effects.emit(RollCreateEffect.Failed)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // UseCase 已经把写库异常收成 Failed，走到这里说明是 ViewModel 自身的问题
                Log.e(TAG, "建卷失败", error)
                _effects.emit(RollCreateEffect.Failed)
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    private inline fun update(transform: (RollCreateForm) -> RollCreateForm) {
        _form.value = transform(_form.value)
    }

    private fun RollCreateForm.toDraft(): FilmRollDraft = FilmRollDraft(
        brand = brand,
        model = model,
        iso = iso,
        format = format,
        nominalFrames = nominalFrames,
        loadedAt = loadedAt,
        note = note,
    )

    companion object {
        private const val TAG = "RollCreateViewModel"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                RollCreateViewModel(createRoll = container.createFilmRollUseCase)
            }
        }
    }
}
