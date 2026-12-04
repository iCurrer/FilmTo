package com.filmto.app.data.local.model

/**
 * 搜索结果行（D49）。
 *
 * 与 [PhotoCardRow] 分开而不是复用它：搜索结果除了卡片要画的东西，
 * 还要多两样**只在这个页面上出现**的信息——
 * 1. 标题与备注（命中常常就发生在备注里，只显示型号+日期会让用户看不出为什么这条被搜到）；
 * 2. 胶卷与帧号的原始两列（详情页跳转、行内副标题都要用，卡片已经不再画它们了，见 D48）。
 *
 * 字段名必须与 `PhotoDao.searchCards` 里的 `AS` 别名一致。
 */
data class PhotoSearchRow(
    val id: Long,
    val thumbnailPath: String,
    val width: Int,
    val height: Int,
    val title: String?,
    val note: String?,
    val filmBrand: String?,
    val filmModel: String?,
    val shotAt: Long?,
    val locationText: String?,
    val frameNo: Int?,
)
