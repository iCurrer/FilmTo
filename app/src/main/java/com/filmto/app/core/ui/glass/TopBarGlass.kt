package com.filmto.app.core.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect

/**
 * 顶栏的模糊半径。
 *
 * 24dp 而不是 Dock 的 30dp：Dock 是一条 64dp 高的窄条，需要更强的模糊才不像「一张磨砂贴纸」；
 * 顶栏是一整块 160dp 以上的大区域，同样半径在大面积上会糊得看不出底下是照片，
 * 变成一块纯灰噪声。24dp 在 160dp 高的区域上仍能辨认出照片的明暗分布。
 */
private val TopBarBlurRadius = 24.dp

/**
 * 顶栏白霜（渐变起点的不透明度）。
 *
 * 0.92 是**逼近实白但不等于实白**：标题区必须压住底下的照片，否则 headlineMedium
 * 的笔画会和照片里的高光连成一片。留 8% 的透出量是为了让人还能察觉「这后面有东西」，
 * 纯 1.0 会让顶栏读起来像一块贴上去的白板，与下方滚动中的照片断层。
 *
 * 对比度：`onBackground` `#1A1A1A` 在 0.92 白霜上（最坏情况背后纯黑照片）
 * 合成 `#F7F7F7`，对比度约 15.6:1，远超 AA。
 */
private const val TopBarFrostAlpha = 0.92f

/**
 * 白霜保持满强度的位置（占顶栏高度的比例）。
 *
 * 0.42 对应「状态栏 + 标题区」的高度预算：状态栏约 24–32dp，标题区约 56dp，
 * 合计 80–88dp；在 190dp 左右的顶栏上，这个比例正好是 0.42–0.46。
 * 这一段必须实白——状态栏图标是系统画的，透出照片会让状态栏文字失去可读性。
 *
 * 从 0.42 到 1.0 是白霜的退场段，也就是用户要的「越往下越透明」。
 */
private const val TopBarFrostSolidStop = 0.42f

/**
 * 降级态的不透明度（无法模糊的设备，含 Android 11 及以下）。
 *
 * 没有模糊时，照片纹理以 8% 的强度直接透上来——没有 blur 打散，看起来就是「渲染漏了」。
 * 所以降级态必须近乎实心，代价是失去渐变（实心没法做渐变退场）。
 */
private const val TopBarFallbackAlpha = 0.98f

/**
 * 顶栏的模糊 + 渐变样式（D36，依赖 Haze 2.2.0 的 `haze-blur`）。
 *
 * ## 这是「渐变模糊」，不是「模糊 + 遮罩」
 *
 * Haze 2.2.0 的 `haze-blur` 有两个能力正好拼成这件事，都不需要额外图层：
 *
 * | 参数 | 作用 | 这里怎么用 |
 * | --- | --- | --- |
 * | `colorEffects(tint(brush))` | 叠加色，且 **`tint` 接受 `Brush`** | 白色渐变：顶部 92% → 0.42 处仍 92% → 底部 0 |
 * | `progressive(verticalGradient)` | **模糊强度**沿轴向衰减 | 顶部 1.0 → 底部 0.0 |
 *
 * 两者叠加的结果：
 * - 顶部（状态栏 + 标题）：满模糊 + 92% 白 → 近白表面，只有 8% 的模糊内容透出
 * - 中部：白霜退场、模糊开始衰减 → 照片以「雾里」的状态出现
 * - 底部：白霜 0、模糊 0 → **与下方清晰照片无缝衔接，没有硬切边**
 *
 * 最后一条是关键。如果只做「恒定模糊 + 白色遮罩」，顶栏下沿会出现一条
 * 「模糊照片 → 清晰照片」的硬分界线，因为模糊在那里突然停止。让 `progressive`
 * 把模糊强度衰减到 0，边界就自己消失了。
 *
 * ## `heightPx` 为什么必须传真实高度
 *
 * `HazeProgressive.verticalGradient` 的 `startY` / `endY` 是**像素**，不是 0–1 比例。
 * 而顶栏高度是 wrap content 的（大字体时统计条会长高），不能用常量。
 * 所以由 `HomeScreen` 用 `onSizeChanged` 测出来再传进来。
 *
 * `heightPx == 0`（首帧尚未测量）时**不设 progressive**：`endY = 0` 会让渐变区间
 * 退化为零长，Haze 内部对强度做范围校验时会抛异常。首帧只有恒定模糊，下一帧即修正。
 *
 * ## 降级
 *
 * `fallbackColorEffect` 是给「无法模糊」的设备用的替代效果。降级态顶栏是一整块
 * 98% 白——**没有渐变**，因为退场的实现依赖模糊强度衰减，没有模糊就没有退场可言。
 * 这是刻意的取舍：宁可失去效果，也不要在低端机上出现「照片纹理直接透上来的裂缝感」。
 *
 * @param heightPx 顶栏实测高度（像素，**含**状态栏 inset）
 */
@Composable
fun rememberTopBarBlurStyle(heightPx: Int): HazeBlurStyle {
    val surface = MaterialTheme.colorScheme.surface
    return remember(surface, heightPx) {
        HazeBlurStyle {
            blurRadius(TopBarBlurRadius)
            colorEffects(
                listOf(
                    HazeColorEffect.tint(
                        Brush.verticalGradient(
                            0f to surface.copy(alpha = TopBarFrostAlpha),
                            TopBarFrostSolidStop to surface.copy(alpha = TopBarFrostAlpha),
                            1f to Color.Transparent,
                        ),
                    ),
                ),
            )
            fallbackColorEffect(
                HazeColorEffect.tint(surface.copy(alpha = TopBarFallbackAlpha)),
            )
            if (heightPx > 0) {
                progressive(
                    HazeProgressive.verticalGradient(
                        startY = 0f,
                        startIntensity = 1f,
                        endY = heightPx.toFloat(),
                        endIntensity = 0f,
                    ),
                )
            }
        }
    }
}
