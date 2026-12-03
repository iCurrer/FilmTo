package com.filmto.app.core.ui.layout

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 一张照片在瀑布流里的「散落」姿态（D24）。
 *
 * 之前是整体旋转（D20）：整个网格作为一个刚体转 -8°，结果是**所有卡片倾角一致**，
 * 读起来像"一张拍歪的网格截图"，而不是"散在桌面上的照片"。
 * 现在改成每张照片各自一个微小的、确定性的倾角 + 一点垂直错位。
 *
 * @property tiltDegrees 卡片自身的旋转角，正值顺时针。范围 ±4.5°，步长 1.5°
 * @property horizontalInsetDp 左右各需要预留的额外空间，避免旋转后的角部压到邻卡
 * @property verticalInsetDp 上下同理
 * @property topJitterDp 额外下移量，制造两列的错位节奏
 */
data class CardScatter(
    val tiltDegrees: Float,
    val horizontalInsetDp: Float,
    val verticalInsetDp: Float,
    val topJitterDp: Float,
)

/** 倾角上限。超过 5° 中文小字开始明显歪，低于 2° 看不出来，等于白转。 */
private const val TILT_STEP_DEGREES = 1.5f

/** 倾角档位数：-3..3 共 7 档，即 ±4.5°。 */
private const val TILT_BUCKETS = 7
private const val TILT_BUCKET_OFFSET = 3

/**
 * 抗重叠余量。
 *
 * 下面用的宽度是「列宽」，但卡片实际宽 = 列宽 − 左右 inset，所以算出来的外扩量偏大、
 * 预留空间偏多。多出来的部分只会让间隙略宽 1–2dp，绝不会导致压图——
 * 方向选错（预留偏小）才会出现角部相撞。
 */
private const val SAFETY_MARGIN_DP = 1f

/** 垂直错位档位：0..6dp。再大就会破坏"两列"的读法，变成随机堆叠。 */
private const val JITTER_BUCKETS = 7

/**
 * 由照片 id 推出稳定的散落姿态。
 *
 * **必须是纯函数且只依赖 id**，不能依赖列表下标或当前滚动位置：
 * - 依赖下标 → 数据变动（导入、删除）时角度整体错位，界面像"重排闪了一下"；
 * - 依赖随机数 → 每次重组都换角度，滚动时照片会自己抖。
 *
 * 打散方式：先用一个奇数大步长乘法把连续 id 摊到不同桶里（相邻 id 落在不同倾角，
 * 不会出现同列同向），再取模。这一步不追求密码学强度，只要稳定、可预期、无相邻重复。
 *
 * @param columnWidthDp 列宽（dp 值）
 * @param cardHeightDp 卡片在未旋转时的高度，= 列宽 / 宽高比
 */
fun computeCardScatter(
    photoId: Long,
    columnWidthDp: Float,
    cardHeightDp: Float,
): CardScatter {
    if (columnWidthDp <= 0f || cardHeightDp <= 0f || !columnWidthDp.isFinite() || !cardHeightDp.isFinite()) {
        // 退化约束（嵌进无界父容器）时不旋转，也不预留空间
        return CardScatter(tiltDegrees = 0f, horizontalInsetDp = 0f, verticalInsetDp = 0f, topJitterDp = 0f)
    }

    val scrambled = photoId * SPREAD_MULTIPLIER
    val tiltBucket = scrambled.nonNegativeMod(TILT_BUCKETS) - TILT_BUCKET_OFFSET
    val tilt = tiltBucket * TILT_STEP_DEGREES

    // 用另一段位取错位量，避免「倾角大 ↔ 下移多」形成可被看出的相关性
    val jitter = (scrambled / TILT_BUCKETS).nonNegativeMod(JITTER_BUCKETS).toFloat()

    val radians = Math.toRadians(tilt.toDouble())
    val sinAbs = abs(sin(radians)).toFloat()
    val cosAbs = abs(cos(radians)).toFloat()

    // 旋转后的包围盒：W' = W·cosθ + H·sinθ，H' = W·sinθ + H·cosθ
    val rotatedWidth = columnWidthDp * cosAbs + cardHeightDp * sinAbs
    val rotatedHeight = columnWidthDp * sinAbs + cardHeightDp * cosAbs

    return CardScatter(
        tiltDegrees = tilt,
        horizontalInsetDp = (rotatedWidth - columnWidthDp) / 2f + SAFETY_MARGIN_DP,
        verticalInsetDp = (rotatedHeight - cardHeightDp) / 2f + SAFETY_MARGIN_DP,
        topJitterDp = jitter,
    )
}

/**
 * 乘法步长。取值要求：与 [TILT_BUCKETS]、[JITTER_BUCKETS] 互质，且足够大，
 * 使相邻 id 的取模结果整体跳开。2654435761 是常用的 32 位黄金比例奇数。
 */
private const val SPREAD_MULTIPLIER = 2654435761L

/** 与 `%` 不同：负数也返回非负结果，避免 id 为负（理论上不会）时角度跳档。 */
private fun Long.nonNegativeMod(divisor: Int): Int {
    val remainder = this % divisor.toLong()
    return (if (remainder < 0L) remainder + divisor else remainder).toInt()
}
