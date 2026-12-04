package com.filmto.app.feature.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.CameraDeviceDetail
import com.filmto.app.domain.model.DeviceArchiveResult
import com.filmto.app.domain.model.DeviceSaveResult
import com.filmto.app.domain.model.DeviceType
import com.filmto.app.domain.repository.DeviceLibraryRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * 设备编辑页的 ViewModel（D51）。
 *
 * ## 为什么用 `open(deviceId)` 而不是构造参数
 *
 * 与照片详情、胶卷详情同一个模式：单实例 + `open(id)`，不为每台设备各留一个
 * ViewModel 实例（`viewModel(key = ...)` 会为看过的每个 id 留一条 Room 观察）。
 *
 * ## 为什么表单自己持有一份副本而不是直接渲染 Flow
 *
 * 表单是可编辑的：用户在输入框里改到一半时，库里任何一次变化（另一台设备归档、
 * 同名冲突被修好）都会把输入冲掉。所以进来时取一次快照，之后只写不读。
 * 这与 `PhotoEditViewModel` 同一个取舍。
 */
class DeviceEditViewModel(
    private val repository: DeviceLibraryRepository,
) : ViewModel() {

    private val _form = MutableStateFlow(DeviceEditForm(id = null))
    val form: StateFlow<DeviceEditForm> = _form.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _effects = Channel<DeviceSaveResult>(Channel.BUFFERED)
    val effects: Flow<DeviceSaveResult> = _effects.receiveAsFlow()

    /** 归档结果单独一条通道：它的提示与"保存"不是同一句话，混用会让界面写两层 when。 */
    private val _archiveEffects = Channel<DeviceArchiveResult>(Channel.BUFFERED)
    val archiveEffects: Flow<DeviceArchiveResult> = _archiveEffects.receiveAsFlow()

    /** 列表页已经取到整台设备时直接填，省一次查询也不会有"进来先闪一屏空表单"。 */
    fun openExisting(device: CameraDeviceDetail) {
        _form.value = DeviceEditForm(
            id = device.id,
            name = device.displayName,
            deviceType = device.deviceType,
            brand = device.brand.orEmpty(),
            model = device.model.orEmpty(),
            format = device.format.orEmpty(),
            note = device.note.orEmpty(),
            isArchived = device.isArchived,
            usedRollCount = device.usedRollCount,
            isLoading = false,
        )
    }

    /** 新增入口：清空并从"镜头"以外的默认值开始。 */
    fun openNew(deviceType: DeviceType = DeviceType.CAMERA) {
        _form.value = DeviceEditForm(id = null, deviceType = deviceType, isLoading = false)
    }

    fun onNameChange(value: String) = update { it.copy(name = value) }

    fun onTypeChange(value: DeviceType) = update { it.copy(deviceType = value) }

    fun onBrandChange(value: String) = update { it.copy(brand = value) }

    fun onModelChange(value: String) = update { it.copy(model = value) }

    fun onFormatChange(value: String) = update { it.copy(format = value) }

    fun onNoteChange(value: String) = update { it.copy(note = value) }

    fun save() {
        val form = _form.value
        if (!form.canSubmit || _isSaving.value) return

        _isSaving.value = true
        viewModelScope.launch {
            val result = try {
                repository.saveDevice(
                    id = form.id,
                    displayName = form.name,
                    brand = form.brand,
                    model = form.model,
                    deviceType = form.deviceType,
                    format = form.format,
                    note = form.note,
                )
            } catch (error: Exception) {
                // 协程取消必须原样抛出：吞掉它会让"用户离开页面"变成"保存悄悄失败"
                if (error is kotlinx.coroutines.CancellationException) throw error
                DeviceSaveResult.Failed
            }
            _isSaving.value = false
            _effects.send(result)
            // 成功不留在这个页面：表单比对的是打开那一刻的快照，留着只会让人误以为
            // "还能再改一次"。返回由界面处理（effect → onBack）
        }
    }

    /**
     * 归档当前设备。
     *
     * **只对已存在的设备可用**：新增一台还没保存的设备没有 id，也就没有可归档的对象。
     * 归档成功后由界面负责返回列表——留在原页会让用户以为"还能撤销"，
     * 而归档没有撤销入口（重新编辑也改不回 `archivedAt`）。
     */
    fun archive() {
        val id = _form.value.id ?: return
        if (_isSaving.value) return

        _isSaving.value = true
        viewModelScope.launch {
            val result = try {
                repository.archiveDevice(id)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                DeviceArchiveResult.Failed
            }
            _isSaving.value = false
            _archiveEffects.send(result)
        }
    }

    /**
     * 离开页面时清空。
     *
     * 不清的话第二次进来会看到上次填了一半的内容——`ViewModel` 挂在 Activity 上，
     * 跨路由存活（同 `RollCreateViewModel.leave`）。
     */
    fun leave() {
        _form.value = DeviceEditForm(id = null)
    }

    private inline fun update(block: (DeviceEditForm) -> DeviceEditForm) {
        _form.value = block(_form.value)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { DeviceEditViewModel(container.deviceLibraryRepository) }
        }
    }
}
