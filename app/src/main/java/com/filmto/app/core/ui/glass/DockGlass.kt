package com.filmto.app.core.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect

/**
 * Dock 毛玻璃材质（DESIGN_BASELINE §6，依赖 Haze 2.2.0）。
 *
 * 只用 `haze` + `haze-blur` 两个模块，不引 `haze-glass`：Glass 的光学核心是**折射**
 * （`refractionStrength` / `surfaceProfile`），在一条 60dp 高的长条胶囊上会把底下的照片
 * 往里"吸"成弧形形变——那是镜片的行为，不是半透明表面的行为。Dock 要的只是
 * 「背后的内容被打散、表面偏白」，这正是 blur + 白色 tint 的语义。
 *
 * ### 0.86 这个白霜不透明度是怎么来的
 *
 * 它是**对比度倒推**的结果，不是审美取值。最坏情况是 Dock 背后压着一张纯黑照片
 * （胶片夜景常见），模糊后仍是黑，白色 tint 合成结果：
 *
 * | 白霜 | 合成后 | InkSecondary `#5C5C5C` 对比度 |
 * | --- | --- | --- |
 * | 0.72 | `#B8B8B8` | 3.37:1 ✗ |
 * | 0.80 | `#CCCCCC` | 4.16:1 ✗ |
 * | **0.86** | **`#DBDBDB`** | **4.79:1 ✓** |
 *
 * 未选中入口的文字是 12sp（`bodySmall`），按 WCAG AA 小字标准必须 ≥ 4.5:1。
 * 想让 Dock 更透，必须同时把未选中文字换成 `Ink`，改为「只靠图标实心/线性区分选中态」，
 * 否则就是拿可读性换通透度。
 *
 * ### 为什么"更透"只能靠模糊半径，不能靠降白霜（D24）
 *
 * 设计稿里的 Dock 能隐约看到照片轮廓，直觉反应是把 0.86 往下调。但上表说明：
 * 降到 0.80 时未选中文字只有 4.16:1，已经低于 AA。所以这轮的处理是
 * **保持 0.86，把模糊半径从 24dp 提到 30dp**——照片色块被摊得更开、边缘更散，
 * 玻璃感来自"后面的东西被打散了"，而不是"白得少一点"。
 * 这是可读性约束下的上限，不是没调到位。
 */
private val DockBlurRadius = 30.dp

/** 白霜不透明度，取值依据见类注释的对比度表。 */
private const val FrostAlpha = 0.86f

/**
 * 降级遮罩不透明度。
 *
 * Android 11（API 30）及以下 Haze 不启用模糊，只画这层遮罩。此时若沿用 0.86，
 * 照片纹理仍会以 14% 的强度透上来——没有模糊打散，看起来就是「渲染漏了」。
 * 所以降级态必须近乎实心。
 */
private const val FallbackAlpha = 0.98f

/** 噪点：大面积模糊在 8bit 色深下容易出现渐变色带，少量噪点可以打散。 */
private const val NoiseFactor = 0.02f

/**
 * 构造 Dock 的模糊样式。
 *
 * 必须 `remember`：Haze 的自建 `HazeBlurStyle` 按**对象身份**比较，每帧重建会触发
 * 无谓的效果更新（官方文档「常见坑」第 3 条）。主题换色时要重建，所以把 `surface` 作为 key。
 */
@Composable
fun rememberDockGlassStyle(): HazeBlurStyle {
    val surface = MaterialTheme.colorScheme.surface
    return remember(surface) {
        HazeBlurStyle {
            blurRadius(DockBlurRadius)
            colorEffects(
                listOf(HazeColorEffect.tint(surface.copy(alpha = FrostAlpha))),
            )
            fallbackColorEffect(HazeColorEffect.tint(surface.copy(alpha = FallbackAlpha)))
            noiseFactor(NoiseFactor)
        }
    }
}
