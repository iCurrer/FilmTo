package com.filmto.app.core.ui.layout

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 单张照片的落位计算，纯函数、无 Compose 依赖。
 *
 * ## 这个文件为什么只剩这么点东西
 *
 * D25–D28 时期，这里的核心是 `computeCollageGroup`：一次排**两张**，
 * 用三角波驱动「整组漂移 / 接缝滑动 / 组内错位」，拼出斜向构图。
 *
 * 但那个设计的产物被用户看出来了——一屏 3 对，每对内部贴死 3dp、
 * 对与对之间松开 12dp，眼睛读到的就是**两条竖轨**。
 * 用户的原话是「不再是以两列，两列的去随机添加」，要的是全局均匀散布。
 *
 * 均匀散布的前提是**取消「组」这一层**：每张照片独占一个世界单元，
 * 横向位置、纵向间距各自抖动（见 `InfiniteCollageGeometry`）。
 * 于是接缝、组内错位、组级漂移这些概念全部失去载体，一并删除。
 *
 * 留下的是两件仍然必需的东西：
 * - **包围盒反解**（[computeSoloCard]）：几何层必须掌握每张照片的**真实占用**，
 *   否则相邻单元的间距预算不算数，压边会失控；
 * - **稳定倾角**（[tiltFor]）：倾角只依赖 `photoId` 与槽位种子，
 *   数据增删时照片不会「自己转起来」。
 */

data class CollagePhoto(
    val photoId: Long,
    /** 原始宽高比 W/H。**直接决定卡片比例与尺寸**（D26 原画幅，不吸附）。 */
    val rawAspectRatio: Float,
    /**
     * 位置扰动种子（D28）。
     *
     * 普通模式下照片只出现一次，倾角只看 `photoId` 就够，因此默认 0。
     * 无界模式会让同一张照片出现在多个槽位，此时若倾角仍只由 id 决定，
     * 每次出现都会是**完全相同的姿态**——那不是「似曾相识」，是像素级复制，
     * 用户一眼就能看出画面在重复。传入槽位序号后，同一张照片在不同位置有不同倾角。
     *
     * 取 0 时与原行为完全一致（`mixHash(0) == 0`），所以老调用点不受影响。
     */
    val slotSeed: Int = 0,
)

/** 一张照片的落位与姿态。坐标均为**旋转后包围盒**的左上角。 */
data class PhotoSlot(
    val photoId: Long,
    val xDp: Float,
    val yDp: Float,
    /** 未旋转的卡片尺寸；实际摆放时用它去 measure。 */
    val widthDp: Float,
    val heightDp: Float,
    val rotationDegrees: Float,
    val rotatedWidthDp: Float,
    val rotatedHeightDp: Float,
    /**
     * 叠放层级。单张散布下每单元只有一张，跨单元的层级由 `CanvasLayer` 的绘制顺序决定；
     * 保留这个字段是因为 D32 允许相邻照片压边，将来若要显式控制前后关系不必改结构。
     */
    val zIndex: Float,
)

/** 一个单元的排布结果（单张散布下恒为 1 张）。 */
data class CollageGroup(
    val slots: List<PhotoSlot>,
    /** 单元高 = 旋转后包围盒高。纵向间距由世界层单独加，不混进来。 */
    val heightDp: Float,
)

/** 可用宽度兜底。输入异常时按此值算，不抛异常也不算出负数。 */
private const val FALLBACK_WIDTH_DP = 320f

// 倾角：1.2° 一档，共 9 档（−4.8°…+4.8°）。
// 低于 2° 看不出来等于白转；高于 5° 卡片上的小字明显歪、且会让包围盒迅速变宽。
private const val TILT_STEP_DEGREES = 1.2f
private const val TILT_BUCKETS = 9
private const val TILT_CENTER = 4

/**
 * 单张照片的落位（D32）。
 *
 * 这个函数只回答一个问题：**给定旋转后包围盒的宽度，未旋转的卡片该多大**。
 *
 * ## 为什么从包围盒反解，而不是先定卡片尺寸再旋转
 *
 * 直接定卡片宽高再旋转，旋转后的包围盒会变宽，必须靠额外留白兜住，
 * 而留白量随角度变化，很容易算出「看起来够、实际差 2dp」的碰撞。
 * 反解之后，几何层掌握的包围盒尺寸就是**真实占用**，相邻单元的距离预算才作数：
 *
 * ```
 * 包围盒宽 = W·|cosθ| + H·|sinθ|，且 H = W / aspect
 * ⇒ W = 包围盒宽 / (|cosθ| + |sinθ| / aspect)
 * ```
 *
 * 代价照实说：倾角越大的照片，卡片本身略小（4.8° 时约小 8%）。
 * 换来的是**零碰撞**与「包围盒宽严格守恒」，不会因为角度变化在某个屏幕宽度下压图。
 *
 * @param boxWidthDp 分配给这张照片的包围盒宽度。抖动与压边预算都由调用方在列距里算好，
 *   这里不再做任何缩小——照片尺寸是用户的明确诉求（「稍微大一点点」）。
 */
fun computeSoloCard(photo: CollagePhoto, boxWidthDp: Float): PhotoSlot {
    val width = if (boxWidthDp.isFinite() && boxWidthDp > 0.01f) boxWidthDp else FALLBACK_WIDTH_DP
    val aspect = saneAspect(photo.rawAspectRatio)
    val tilt = tiltFor(photo.photoId, photo.slotSeed)
    val radians = Math.toRadians(tilt.toDouble())
    val cosAbs = abs(cos(radians)).toFloat()
    val sinAbs = abs(sin(radians)).toFloat()

    val cardWidth = width / (cosAbs + sinAbs / aspect)
    val cardHeight = cardWidth / aspect

    return PhotoSlot(
        photoId = photo.photoId,
        // 单张散布：卡片在单元内居中，横向抖动由世界层加到单元坐标上，
        // 所以这里恒为 0——不要把抖动写进槽位，否则渲染层会重复施加一次
        xDp = 0f,
        yDp = 0f,
        widthDp = cardWidth,
        heightDp = cardHeight,
        rotationDegrees = tilt,
        rotatedWidthDp = cardWidth * cosAbs + cardHeight * sinAbs,
        rotatedHeightDp = cardWidth * sinAbs + cardHeight * cosAbs,
        zIndex = 0f,
    )
}

/**
 * 比例合法性兜底（D26：原画幅，不吸附）。
 *
 * 这里**不做任何视觉归一**：3:2 就按 3:2 画，6×6 就按 1:1 画。
 * 只挡住坏数据——尺寸为 0（缩略图生成失败）或非有限值时回退到 3:4，
 * 否则卡片宽高会算出 0 或 NaN。
 *
 * 常见比例（135 的 3:2、120 的 1:1 与 4:3、XPan 的 1:2.7）之间的高度差本来就大，
 * 这是照片墙的真实节奏，不是需要被「修正」的缺陷。夹取上限只在 [CollagePhoto] 的
 * 入口侧（`PhotoCard.rawAspectRatio`）做，目的是防一张照片撑满整屏，不是改画幅。
 */
private fun saneAspect(raw: Float): Float =
    if (raw.isFinite() && raw > 0.01f) raw else 0.75f

/**
 * 由照片 id 与槽位种子推出稳定倾角。
 *
 * **必须只依赖 id + 槽位种子**：依赖下标会在增删数据时让所有角度整体错位，
 * 依赖随机数会在重组时抖动——两者都会让拖动中的照片「自己动起来」。
 *
 * 打散方式用 lowbias32（乘法 + 异或移位的混淆器），而不是「乘以一个奇数再取模」：
 * 后者对连续 id 恒等于一个固定步长（16807×k mod 9 永远是同一个跳法），
 * 于是相邻照片的角度会排成等差阶梯——连着看就是一条斜着一路歪下去的表格。
 * 混淆器让相邻 id 的结果互不相关，才谈得上「有规律但不机械」。
 */
private fun tiltFor(photoId: Long, slotSeed: Int): Float {
    // slotSeed 先过一遍混淆器再异或：直接 `photoId xor slotSeed` 会让相邻槽位
    // 只差最低几位，高层比特不变，倾角照样排成阶梯
    val composed = photoId.toInt() xor mixHash(slotSeed)
    val bucket = (mixHash(composed) ushr 1) % TILT_BUCKETS - TILT_CENTER
    return bucket * TILT_STEP_DEGREES
}

/**
 * lowbias32：三次「异或右移 + 乘奇数」，把一个 int 摊成雪崩分布的另一个 int。
 *
 * 用途只是打散，不追求密码学强度。选它是因为实现只有 6 行、无状态、跨平台确定。
 * `InfiniteCollageGeometry` 也用它来生成单元抖动与间距抖动，那两处同样是每帧热路径，
 * 所以这里不做任何对象分配。
 */
internal fun mixHash(value: Int): Int {
    var x = value
    x = x xor (x ushr 16)
    x *= 0x7FEB352D
    x = x xor (x ushr 15)
    x *= -0x7B935975 // 0x846CA68B
    x = x xor (x ushr 16)
    return x
}
