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
     * 原始宽高比 W/H，**不做视觉夹取**，只做合法性兜底。
     *
     * 展示尺寸不再由它直接决定：拼贴布局会把比例吸附到 3:4 / 4:5 / 1:1 / 3:2 四个预设，
     * 并按旋转包围盒反解卡片宽高（见 `core/ui/layout/CollageGeometry.kt`）。
     * 因此这里只需要判断横竖与大致区间，不需要把它夹成「能放得下文字」的值——
     * 那种夹取属于版式决策，不该埋在领域模型里。
     */
    val rawAspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(MIN_RAW_ASPECT, MAX_RAW_ASPECT)
        } else {
            3f / 4f
        }

    private companion object {
        /** 0.4:1 已是最极端的拼接长条，再超出就是尺寸数据坏了。 */
        const val MIN_RAW_ASPECT = 0.4f

        /** 2.5:1 已超过常见全景，再宽也是数据异常。 */
        const val MAX_RAW_ASPECT = 2.5f
    }
}
