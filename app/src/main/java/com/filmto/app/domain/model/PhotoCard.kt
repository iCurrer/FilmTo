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
     * 原始宽高比 W/H，**直接决定照片墙上的展示比例**（D26：原画幅、不裁切）。
     *
     * 拼贴布局用它按旋转包围盒反解卡片宽高（见 `core/ui/layout/CollageGeometry.kt`），
     * 卡片比例因此恒等于原图比例，图片以 `Fit` 落进去后不会掉一丝画面。
     *
     * 这里的两端只是**防爆值**，不是「把画幅改成能放下文字的样子」：
     * 0.4 以下会是一整屏高的长条、2.5 以上会是一条缝，那是坏数据而不是照片。
     * 真实胶片比例（135 的 3:2、120 的 1:1 / 4:3、XPan 的 1:2.7）全部落在区间内，
     * 一个都不会被改写。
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
