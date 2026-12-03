package com.filmto.app.data.local.model

import com.filmto.app.domain.model.RollStatus

/**
 * 照片详情的数据库投影。
 *
 * 一条记录跨 6 张表：照片 → 资产 → 胶卷 → 型号 → 设备 → 帧。
 * 用一次 `LEFT JOIN` 拿全，而不是让上层按 id 逐层查询——详情页是单条读取，
 * 六次往返的延迟在低端机上就是一次可见的白屏。
 *
 * 字段名必须与 DAO 查询里的 `AS` 别名一致。除 `id` 与资产字段外全部可空：
 * 历史补档照片允许没有任何关联（PRD F1「允许照片无任何关联」）。
 */
data class PhotoDetailRow(
    val id: Long,
    val localPath: String,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val mimeType: String,
    val title: String?,
    val note: String?,
    val shotAt: Long?,
    val developedAt: Long?,
    val locationText: String?,
    val frameNo: Int?,
    val filmBrand: String?,
    val filmModel: String?,
    val filmFormat: String?,
    val filmIso: Int?,
    val rollId: Long?,
    /** 经 [com.filmto.app.data.local.EnumConverters] 转换，库里存枚举名。 */
    val rollStatus: RollStatus?,
    val cameraName: String?,
    val aperture: String?,
    val shutter: String?,
    val exposureComp: String?,
)
