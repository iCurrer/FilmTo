package com.filmto.app.data.local.model

/**
 * 设备库列表行（D51）。
 *
 * 与 `CameraDeviceEntity` 分开的理由同其他投影：列表要的两样东西实体里没有——
 * 一是"这台生产过多少卷"（跨表聚合），二是把 `archivedAt` 与 `deviceType`
 * 从存储类型换成领域类型的时机（投影层做，界面就不用碰字符串）。
 *
 * 字段名必须与 `CameraDeviceDao.observeDeviceDetails` 的 `AS` 别名一致。
 */
data class CameraDeviceDetailRow(
    val id: Long,
    val displayName: String,
    val brand: String?,
    val model: String?,
    /** 存储为枚举名（`CAMERA` / `LENS`），映射时容错为 `CAMERA`。 */
    val deviceType: String,
    val format: String?,
    val note: String?,
    /** null 表示未归档。 */
    val archivedAt: Long?,
    val usedRollCount: Int,
)
