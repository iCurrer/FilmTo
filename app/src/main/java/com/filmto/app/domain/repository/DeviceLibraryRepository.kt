package com.filmto.app.domain.repository

import com.filmto.app.domain.model.CameraDeviceDetail
import com.filmto.app.domain.model.DeviceArchiveResult
import com.filmto.app.domain.model.DeviceSaveResult
import com.filmto.app.domain.model.DeviceType
import kotlinx.coroutines.flow.Flow

/**
 * 设备库的编辑契约（F3，D51）。
 *
 * 与 [CameraRepository] 分工：那边是"选择器要的只读两字段"，这里是设备页要的
 * 完整读写。合成一个接口会让建卷页的调用方也能看见 `archive`、`save`——
 * 一个只该在设备页发生的动作，出现在建卷页的类型提示里就是误用入口。
 */
interface DeviceLibraryRepository {

    /** 设备列表（含已归档的，由界面按 [CameraDeviceDetail.isArchived] 分组）。 */
    fun observeDevices(): Flow<List<CameraDeviceDetail>>

    /**
     * 新增或更新一台设备。
     *
     * @param id null 表示新增。
     * @return 分五种结果，见 [DeviceSaveResult]。
     */
    suspend fun saveDevice(
        id: Long?,
        displayName: String,
        brand: String?,
        model: String?,
        deviceType: DeviceType,
        format: String?,
        note: String?,
    ): DeviceSaveResult

    /**
     * 归档一台设备。
     *
     * **这是唯一的"移除"方式**：被引用过的设备物理删除会让历史档案失去设备名，
     * 所以本接口不提供 `delete`。用户看到的是"归档"，语义是"这台不再用于新卷"。
     */
    suspend fun archiveDevice(id: Long): DeviceArchiveResult
}
