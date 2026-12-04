package com.filmto.app.feature.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.R
import com.filmto.app.core.di.AppContainer
import com.filmto.app.data.repository.OfflineDeviceLibraryRepository
import com.filmto.app.domain.model.CameraDeviceDetail
import com.filmto.app.domain.model.DeviceArchiveResult
import com.filmto.app.domain.model.DeviceFormError
import com.filmto.app.domain.model.DeviceSaveResult
import com.filmto.app.domain.model.DeviceType
import com.filmto.app.domain.repository.DeviceLibraryRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * 设备库列表的 ViewModel（D51）。
 *
 * ## 分组在 ViewModel 做，不在界面做
 *
 * "在用 / 已归档"两组的判据是一条业务规则（归档 = 不再用于新卷），
 * 放进 Composable 会让下一个入口（比如首页统计点进去）再判一次。
 * 数据层已经按"未归档在前"排好序，这里只切两段。
 */
class DeviceListViewModel(
    private val repository: DeviceLibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<DeviceListUiState>(DeviceListUiState.Loading)
    val uiState: StateFlow<DeviceListUiState> = _uiState.asStateFlow()

    private val _effects = Channel<DeviceArchiveResult>(Channel.BUFFERED)
    val effects: Flow<DeviceArchiveResult> = _effects.receiveAsFlow()

    private val devices: Flow<List<CameraDeviceDetail>> = repository.observeDevices()

    init {
        viewModelScope.launch {
            devices
                .map<List<CameraDeviceDetail>, DeviceListUiState> { list ->
                    DeviceListUiState.Content(
                        active = list.filterNot { it.isArchived },
                        archived = list.filter { it.isArchived },
                    )
                }
                .catch { _uiState.value = DeviceListUiState.Failed }
                .collect { _uiState.value = it }
        }
    }

    /**
     * 归档。成功与失败都走 effect 通道：归档是"发生即过去"的事件，
     * 放进 UiState 会在旋屏重建时重放成"又归档了一次"。
     */
    fun archive(id: Long) {
        viewModelScope.launch {
            _effects.send(DeviceArchiveRepositoryWrapper.archive(repository, id))
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { DeviceListViewModel(container.deviceLibraryRepository) }
        }
    }
}

/**
 * 把仓储的归档调用包成不抛异常的一步。
 *
 * 单独一个对象而不是内联 try/catch：`archive` 与测试里的假仓储走同一条路，
 * 保证"任何异常都折成 Failed"这条规则只有一份实现。
 */
internal object DeviceArchiveRepositoryWrapper {
    suspend fun archive(repository: DeviceLibraryRepository, id: Long): DeviceArchiveResult =
        try {
            repository.archiveDevice(id)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            DeviceArchiveResult.Failed
        }
}

/** 归档结果的提示文案。放在这里而不是界面，是因为它要被两处（列表与编辑页）共用。 */
@androidx.annotation.StringRes
fun DeviceArchiveResult.messageRes(): Int = when (this) {
    DeviceArchiveResult.Archived -> R.string.device_archive_done
    DeviceArchiveResult.NotFound -> R.string.device_error_not_found
    DeviceArchiveResult.Failed -> R.string.device_error_failed
}

/**
 * 保存结果的提示文案。
 *
 * `NameTaken` 的文案带一个 `%1$s`（冲突的名字），调用方必须传参；
 * 其余无参。两个分支分开放而不是"统一带参"，是因为空参格式化会显示成
 * "已经有一台叫「」"，比不提示更让人困惑。
 */
@androidx.annotation.StringRes
fun DeviceSaveResult.messageRes(): Int = when (this) {
    is DeviceSaveResult.Saved -> R.string.device_save_done
    is DeviceSaveResult.NameTaken -> R.string.device_error_name_taken
    is DeviceSaveResult.Invalid -> when (error) {
        DeviceFormError.NAME_BLANK -> R.string.device_error_name_blank
        DeviceFormError.TEXT_TOO_LONG -> R.string.device_error_text_too_long
    }

    DeviceSaveResult.NotFound -> R.string.device_error_not_found
    DeviceSaveResult.Failed -> R.string.device_error_failed
}

/** 保存成功不需要提示（页面会自己返回），只需要判断"是不是要走错误分支"。 */
fun DeviceSaveResult.isSuccess(): Boolean = this is DeviceSaveResult.Saved

/** 类型标签的文案。 */
@androidx.annotation.StringRes
fun DeviceType.labelRes(): Int = when (this) {
    DeviceType.CAMERA -> R.string.device_type_camera
    DeviceType.LENS -> R.string.device_type_lens
}
