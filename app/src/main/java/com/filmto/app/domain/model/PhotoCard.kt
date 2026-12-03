package com.filmto.app.domain.model

/**
 * 首页瀑布流卡片的展示模型。
 *
 * 只包含卡片上真正会显示的信息（DESIGN_BASELINE §5.1），不整表搬运实体：
 * 卡片渲染是滚动热点，字段多一个就多一次对象分配与内存占用。
 */
data class PhotoCard(
    val id: Long,
    /** 缩略图的绝对路径，可直接交给图片加载器；为空串表示缩略图缺失。 */
    val thumbnailPath: String,
    val width: Int,
    val height: Int,
    /** 形如 "Kodak Gold 200"；无胶卷关联时为 null，卡片不显示该行。 */
    val filmStockLabel: String?,
    val shotAt: Long?,
    val locationText: String?,
    /** 帧号（D18）。无胶卷关联或未记帧时为 null，不显示角标。 */
    val frameNo: Int?,
) {
    /**
     * 宽高比，供瀑布流占位使用。
     * 尺寸异常（0 或负数，例如缩略图生成失败）时回退到 3:4，避免高度为 0 导致卡片塌成一条线。
     */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height.toFloat() else 3f / 4f
}
