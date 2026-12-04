package com.filmto.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 设置页状态。现在只有一个字段，但它来自异步存储，所以仍然需要 UiState 这一层。 */
data class SettingsUiState(
    val layoutMode: LayoutMode = LayoutMode.DEFAULT,
)

/**
 * 设置页状态持有者（D29）。
 *
 * 这里**没有**本地副本，界面显示的就是 DataStore 里的值：
 * 点一下 → 写入 → Flow 发射新值 → 界面刷新。中间不存"正在切换"的临时状态，
 * 因为写入是毫秒级的，加一个乐观更新只会让「写失败时界面显示 A、实际是 B」成为可能。
 */
class SettingsViewModel(
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = settings.layoutMode
        .map { SettingsUiState(layoutMode = it) }
        .stateIn(
            scope = viewModelScope,
            // 5000ms：切到后台再回来不必重读文件，但也不会永久订阅
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(),
        )

    fun selectLayoutMode(mode: LayoutMode) {
        viewModelScope.launch { settings.setLayoutMode(mode) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SettingsViewModel(settings = container.settingsRepository)
            }
        }
    }
}
