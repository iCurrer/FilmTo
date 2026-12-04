package com.filmto.app.domain.repository

import com.filmto.app.domain.model.CameraDevice
import kotlinx.coroutines.flow.Flow

/** 相机设备的读取契约。 */
interface CameraRepository {

    /** 未归档（可选用）的设备数。归档设备不计入统计。 */
    fun observeActiveDeviceCount(): Flow<Int>

    /**
     * 可选用的设备列表（D42），按显示名排序。
     *
     * 建卷页的相机选择器用它。只返回未归档的设备：归档表示"这台不再用于新卷"，
     * 但它仍能在历史记录里解析出名字（归档不删行）。
     */
    fun observeActiveDevices(): Flow<List<CameraDevice>>

    /**
     * 快速添加一台相机（D42）。
     *
     * 只填显示名——设备库页面（F3）还没做，但建卷时必须能选到一台机器，
     * 否则"可以从已有设备库选择"这条永远无法满足。品牌型号卡口等字段等设备库
     * 落地时再补：现在硬塞一个九字段表单到建卷页里，等于把建卷页变成第二个设备页。
     *
     * 空名与纯空格由实现层拒绝（返回 null），**不建无名设备**。
     */
    suspend fun addDevice(displayName: String): CameraDevice?
}
