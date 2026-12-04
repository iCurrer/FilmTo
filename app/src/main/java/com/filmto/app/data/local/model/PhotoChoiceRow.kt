package com.filmto.app.data.local.model

/**
 * 帧关联选择器的一张候选照片（D46）。
 *
 * 只取四列：缩略图、尺寸、拍摄时间。选择器是一张网格，多读一列都是白读——
 * 这里刻意不复用 `PhotoCardRow`（它带胶卷品牌/型号、地点、帧号），
 * 因为候选照片的**定义**就是「还没有归帧」，那些字段全是 null 或无关值。
 *
 * [thumbnailPath] 是 `photo_assets` 里的**相对路径**，由仓储拼成绝对路径后
 * 才交给界面（D46，规则见 `absoluteMediaPath`）。
 */
data class PhotoChoiceRow(
    val id: Long,
    val thumbnailPath: String,
    val width: Int,
    val height: Int,
    val shotAt: Long?,
)
