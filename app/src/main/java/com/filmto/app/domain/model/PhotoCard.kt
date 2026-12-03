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
     *
     * 做了两件事，都不能省：
     * 1. 尺寸异常（0 或负数，例如缩略图生成失败）时回退到 3:4，避免高度为 0 把卡片压成一条线；
     * 2. 夹到 `0.66..1.4`：全景图（6:1）会让卡片只剩 29dp 高，叠在上面的型号与日期必然溢出；
     *    超长竖幅（如 6×17 底片拼接）会撑出一整屏，把瀑布流的节奏彻底打断。
     *    夹取不改变裁切比例，只改变卡片高度——照片本身仍按 `Crop` 居中填充。
     *
     * 上限从 1.6 收到 1.4（D24）：照片墙以竖版为主（3:4 / 4:5），
     * 允许一张 8:5 的横图会把两列的节奏打断成"一高一矮"的随机堆叠。
     */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        } else {
            3f / 4f
        }

    private companion object {
        /** 3:5 竖幅上限，再长就只剩一条缝。 */
        const val MIN_ASPECT_RATIO = 0.66f

        /** 7:5 横幅上限，保证卡片高度仍容得下两行文字（≥ 109dp @ 175dp 列宽）。 */
        const val MAX_ASPECT_RATIO = 1.4f
    }
}
