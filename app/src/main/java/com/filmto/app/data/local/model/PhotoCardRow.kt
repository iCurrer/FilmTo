package com.filmto.app.data.local.model

/**
 * 瀑布流卡片的数据库投影。
 *
 * 用投影而不是直接返回实体：卡片只需要 9 个字段，查整行会把 note、checksum 等
 * 大字段一起读进内存，在滚动列表里属于纯粹浪费。
 * 字段名必须与 DAO 查询里的 `AS` 别名一致。
 */
data class PhotoCardRow(
    val id: Long,
    val thumbnailPath: String,
    val width: Int,
    val height: Int,
    val filmBrand: String?,
    val filmModel: String?,
    val shotAt: Long?,
    val locationText: String?,
    val frameNo: Int?,
)
