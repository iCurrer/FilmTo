package com.filmto.app.core.ui.layout

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 旋转网格的几何反算结果，全部是 dp 绝对值（不是偏移量）。
 *
 * @property widthDp  旋转后网格自身的宽度，必须大于视口宽度
 * @property heightDp 旋转后网格自身的高度，必须大于视口高度
 * @property horizontalInsetDp 左右各需要额外吃进多少 dp 的 padding，才能让内容宽度回到视口宽度
 * @property verticalInsetDp   上下同理
 * @property isRotated 是否真的旋转了。为 false 时其余字段等于视口尺寸、inset 为 0
 */
data class RotatedGridGeometry(
    val widthDp: Float,
    val heightDp: Float,
    val horizontalInsetDp: Float,
    val verticalInsetDp: Float,
    val isRotated: Boolean,
)

/**
 * 保险余量：包围盒公式给出的是「刚好贴合」的尺寸，四角恰好落在网格边界上。
 * 加上 1dp 的余量，避免亚像素舍入在角上露出 1px 白缝。
 */
private const val COVER_MARGIN_DP = 2f

/**
 * 反算「把一个矩形网格旋转 [angleDegrees] 后铺满视口」所需的尺寸与内边距。
 *
 * **为什么要算而不是固定写个大数**：写死一个放大量（例如宽 ×1.5）在某个屏幕比例下
 * 必然不够用，表现为四个角露出背景空白，而且只在特定机型上出现。这里按旋转矩形的
 * 包围盒精确求解，任何视口比例都成立。
 *
 * 数学：矩形旋转 θ 后的包围盒为 `W·|cosθ| + H·|sinθ|` × `W·|sinθ| + H·|cosθ|`。
 * 网格必须至少这么大，才能让旋转后的四边完整覆盖原视口。
 *
 * **列宽守恒**：多出来的宽度不是内容宽度，全部注入左右内边距。
 * 因为 `availableWidth = widthDp − 2·horizontalInsetDp ≡ viewportWidthDp`，
 * 旋转前后列宽完全一致——否则卡片会被悄悄放大，一屏少看到一张。
 *
 * @param viewportWidthDp 可见区域宽
 * @param viewportHeightDp 可见区域高
 * @param angleDegrees Compose `rotationZ` 语义：正值顺时针，负值逆时针
 */
fun computeRotatedGridGeometry(
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    angleDegrees: Float,
): RotatedGridGeometry {
    val usable = angleDegrees != 0f &&
        viewportWidthDp.isFinite() &&
        viewportHeightDp.isFinite() &&
        viewportWidthDp > 0f &&
        viewportHeightDp > 0f

    if (!usable) {
        // 无限约束（例如嵌进 LazyColumn）时无法反算，退回正交版式——宁可没有倾斜，
        // 也不要让 requiredSize 拿到 NaN/Infinity 把布局打崩
        return RotatedGridGeometry(
            widthDp = viewportWidthDp,
            heightDp = viewportHeightDp,
            horizontalInsetDp = 0f,
            verticalInsetDp = 0f,
            isRotated = false,
        )
    }

    val radians = Math.toRadians(angleDegrees.toDouble())
    val sinAbs = abs(sin(radians)).toFloat()
    val cosAbs = abs(cos(radians)).toFloat()

    val width = viewportWidthDp * cosAbs + viewportHeightDp * sinAbs + COVER_MARGIN_DP
    val height = viewportWidthDp * sinAbs + viewportHeightDp * cosAbs + COVER_MARGIN_DP

    return RotatedGridGeometry(
        widthDp = width,
        heightDp = height,
        horizontalInsetDp = (width - viewportWidthDp) / 2f,
        verticalInsetDp = (height - viewportHeightDp) / 2f,
        isRotated = true,
    )
}
