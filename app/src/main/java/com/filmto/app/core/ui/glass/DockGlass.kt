package com.filmto.app.core.ui.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import dev.chrisbanes.haze.glass.GlassStyle

/**
 * Dock 的折射玻璃材质（D34，依赖 Haze 2.2.0 的 `haze-glass`）。
 *
 * ## 从 blur 换成 glass 换到了什么
 *
 * `haze-blur` 只做「采样 → 模糊 → 上色」，玻璃感全部来自白色 tint 的浓淡。
 * `haze-glass` 在其上多了**折射**（`optics`）、**边缘高光**（`rimHighlight` / `edgeOutline`）
 * 与**镜面反光**（`specularIntensity`）——这三样是「像一块玻璃」而非「像一张白色圆角卡片」
 * 的来源。代价是每条 glass 的 draw 里有额外 pass，且**不能像 blur 那样只靠一个半径调成本**。
 *
 * ## 一个必须先知道的前提（D35）
 *
 * `GlassStyle.regular` / `clear` 是**完整配方，不是基底**：`.then {}` 只覆盖写出来的项，
 * 没写到的全部继承内置默认值，而那些默认值里 `edgeOutline` 是 `Black @ 58%`。
 * 所以在近白的 Dock 上不加处理就会出现一条黑边框。本文件的两个样式都显式覆盖了它。
 *
 * ## 白霜浓度为什么还是 0.86
 *
 * 这个值不是审美取值，是**对比度倒推**的结果，换材质不改这个推导。最坏情况是 Dock 背后
 * 压着一张纯黑照片（胶片夜景常见），模糊后仍是黑，白色 tint 合成结果：
 *
 * | 白霜 | 合成后 | `onSurfaceVariant` `#5C5C5C` 对比度 |
 * | --- | --- | --- |
 * | 0.72 | `#B8B8B8` | 3.37:1 ✗ |
 * | 0.80 | `#CCCCCC` | 4.16:1 ✗ |
 * | **0.86** | **`#DBDBDB`** | **4.79:1 ✓** |
 *
 * 未选中入口的文字是 12sp（`bodySmall`），按 WCAG AA 小字标准必须 ≥ 4.5:1。
 * 想让 Dock 更透，必须同时把未选中文字换成 `onSurface`，否则就是拿可读性换通透度。
 *
 * **注意（待真机确认）**：`GlassStyle` 的 `tint` 语义与 `HazeBlurStyle` 的
 * `HazeColorEffect.tint` 不完全等价——后者是直接混进采样结果，前者还受 `alpha` /
 * `contrast` / `whitePoint` 影响。所以同样填 0.86，最终白度未必与旧实现逐像素相同。
 * 真机截图后应回写本表；若实测偏暗，先调 `GlassDefaults` 的 `alpha`，不要直接降 tint，
 * 那会破坏上面这张对比度表的前提。
 */
private const val DockFrostAlpha = 0.86f

/**
 * 选中胶囊的白霜浓度（`GlassStyle.clear`）。
 *
 * ## 真机实测把下限钉死了（D51 修复）
 *
 * 曾试过 0.25（想让玻璃更透、更像"能看见背后"）：真机量到胶囊内 luma **102**，
 * 选中文字 `#111` 在上面只有 **2.65:1** —— 标签直接读不清。
 *
 * | 白霜 | 背后近黑时的合成 | `#111` 文字对比 | 结论 |
 * | --- | --- | --- | --- |
 * | 0.25 | `#585858` | 2.65:1 | ✗ 不可读 |
 * | 0.40 | `#797979` | 4.34:1 | ✗ 差一点 |
 * | **0.55** | **`#9B9B9B`** | **6.79:1** | ✓ 有余量 |
 * | 0.62（原值） | `#AAAAAA` | 8.13:1 | ✓ 但更偏实心 |
 *
 * 取 **0.55**：既过 AA 且留 2.2 的余量，又比原来的 0.62 更透一点。
 *
 * ## 边界不归它管（这是本次修复最关键的一条）
 *
 * 白霜高低决定"能不能看见背后"，**不决定"哪一格被选中"**：
 * 在 `#F0F0F0` 的本体上，0.55 的合成色 `#F4F4F4` 与本体只差 luma 4。
 * 选中信号由**纯白 rim 描边**承担（255 vs 240，差 15，1.140:1）。
 * 别再用"调白霜"去解决"看不出选中"——那是两个不同的通道。
 *
 * ## 以下为旧版推导（0.62 的来历，保留作对照）
 *
 *
 * | 白霜 | 合成后 | `onSurface` `#1A1A1A` 对比度 |
 * | --- | --- | --- |
 * | 0.55 | `#8C8C8C` | 5.23:1 ✓ |
 * | **0.62** | **`#9E9E9E`** | **6.47:1 ✓** |
 *
 * 取 0.62 而不是 0.55：胶囊要能看出「比 Dock 更透」才叫 clear，但也不能透到
 * 图标边缘开始发虚。0.62 是这两条之间余量最大的点。
 *
 * **但有一个必须同时满足的前提**：未选中项一旦被胶囊盖住（拖动经过时），
 * 它的 `onSurfaceVariant` 在这层白霜上只有 3.4:1，不达标。所以拖动期间所有入口的
 * 内容色必须临时提到 `onSurface`——这条约束在 `FilmtoDock` 里实现，不能删。
 */
private const val SelectionFrostAlpha = 0.55f

/**
 * 降级遮罩不透明度。
 *
 * Android 11（API 30）及以下 Haze 不启用模糊与折射，只用这层颜色兜底。此时若沿用 0.86，
 * 照片纹理仍会以 14% 的强度透上来——没有模糊打散，看起来就是「渲染漏了」。
 * 所以降级态必须近乎实心。
 */
private const val FallbackAlpha = 0.98f

/** 胶囊圆角百分比。50% = 纯半圆，与 Dock 外轮廓的曲率语言一致。 */
private const val CapsuleCornerPercent = 50

/**
 * 边缘描边（D35）。**必须显式覆盖，不能吃 `GlassStyle.regular` / `clear` 的默认值。**
 *
 * ## 默认值是什么，为什么在这里是错的
 *
 * 反编译 `haze-glass-2.2.0` 得到的浅色内置样式：
 *
 * | 参数 | `regular` 默认 | `clear` 默认 |
 * | --- | --- | --- |
 * | `edgeOutline.color` | `Black @ 58%` | `Black @ 58%` |
 * | `edgeOutline.width` | `0.7dp` | `0.7dp` |
 * | `edgeShadow.color` | `Black @ 14%` | `Black @ 10%` |
 *
 * 这套值是为「深色壁纸上的液体玻璃」调的：玻璃有厚度，边缘背光 → 一圈暗线。
 * 但本项目的 Dock 背后是**照片墙**，且白霜 0.86 已经把 Dock 压成近白表面
 * （`#DBDBDB`）。此时 58% 黑描边读起来不是「玻璃厚度」，而是「一个没删掉的
 * `1dp Black border`」——外面还有 12dp 的 `Modifier.shadow` 灰晕，两层脏叠在一起。
 *
 * ## 改成什么
 *
 * | 参数 | 新值 | 理由 |
 * | --- | --- | --- |
 * | `edgeOutline.color` | `White @ 72%` | 浅色玻璃的边缘应由**受光高光**表达。`#DBDBDB` 底上合成约 `#F2F2F2`，与纯白照片（`#FFFFFF`）仍留 13 级差，不会糊成一片 |
 * | `edgeOutline.width` | `0.9dp` | 0.7dp 在 xxhdpi（2.6x）上不到 2px，抗锯齿后是一条发脏的虚边；0.9dp 稳定落 2–3px |
 * | `edgeOutline.topAndBottomStrength` | `0.9` | 光在顶部（`lightPosition` 默认 TopCenter），顶弧最亮、左右收淡，符合真实受光 |
 * | `edgeShadow` | `Transparent` | 外轮廓区分交给 `Modifier.shadow` 的 ambient/spot（8% + 12% 黑）。玻璃再自压一层内暗边 = 双重描边 |
 *
 * 一条**不能顺手改**的约束：这张表只对浅色主题成立。深色主题下 `surface` 本身是深的，
 * 白色描边会变成一圈亮框（同样丑），届时需要另推一套深色值
 * （推测方向：`White @ 30%` + `Black @ 20%` 的 edgeShadow）。**待真机验证**。
 */
private val DockEdgeOutlineColor = Color.White.copy(alpha = 0.95f)
private val DockEdgeOutlineWidth = 0.9.dp
private const val DockEdgeOutlineTopBottomStrength = 0.9f

/**
 * 构造 Dock 本体的玻璃样式：**regular**。
 *
 * regular 的语义是「有厚度、能看清自己是一块材质」——用在 64dp 高的长条上，
 * 折射不会把底下的照片吸成夸张的弧形（clear 更平，但作为 Dock 的底子会显得薄）。
 *
 * 必须 `remember`：Haze 的 Style 按**对象身份**比较，每帧重建会触发无谓的效果更新。
 * 主题换色时要重建，所以把 `surface` 作为 key。
 *
 * @param compact 画布拖动/惯性中（D33）。此时只关 `specularIntensity` 这一个 pass，
 *   而不是降模糊半径——glass 的模糊半径藏在 `optics` 里的 `OpticalSizeValue` 中，
 *   改它要重建整个 `GlassOptics`，而关高光只要一个 0。视觉代价是拖动瞬间 Dock 边缘
 *   的镜面反光消失，注意力在手指下方时几乎看不出。**描边不在这一档里**，见 D35。
 */
@Composable
fun rememberDockGlassStyle(compact: Boolean = false): GlassStyle {
    val surface = MaterialTheme.colorScheme.surface
    return remember(surface, compact) {
        GlassStyle.regular.then {
            shape(ContinuousRoundedCornerShape(CapsuleCornerPercent))
            tint(surface.copy(alpha = DockFrostAlpha))
            fallbackColor(surface.copy(alpha = FallbackAlpha))
            // 覆盖内置的黑描边与黑边缘影：它们是「深色壁纸上的玻璃」的取值，
            // 在近白 Dock 上会读成一条黑边框（D35，理由见上方常量注释）
            edgeOutline(
                color = DockEdgeOutlineColor,
                width = DockEdgeOutlineWidth,
                topAndBottomStrength = DockEdgeOutlineTopBottomStrength,
            )
            edgeShadow(Color.Transparent)
            if (compact) {
                // 镜面反光是在折射结果上再走一遍 shader；画面每帧都在动的时候
                // 看不出差别，属于白付成本。
                //
                // 不在这里动 edgeOutline：拖动开始/结束的瞬间描边若跳变，
                // 会比高光消失更显眼。描边是常驻常量，不是性能档位。
                specularIntensity(0f)
            }
        }
    }
}

/**
 * 构造选中胶囊的玻璃样式：**clear**。
 *
 * clear 与 regular 的差别是「更贴背景」：折射更弱、边缘更薄、光线响应更小。
 * 用在这里正好——胶囊是**浮在 regular 层之上的一小块**，如果它也走 regular，
 * 两层的光学特征叠加会显得「厚得发假」。
 *
 * 形状用 [ContinuousRoundedCornerShape] 而不是 `RoundedCornerShape(percent = 50)`：
 * iOS 的胶囊不是正圆弧，而是曲率连续变化的超椭圆（superellipse），
 * 在 52dp 这种小尺寸上，正圆弧的「直线段接圆角」过渡会看得出来。
 */
@Composable
fun rememberSelectionGlassStyle(): GlassStyle {
    val surface = MaterialTheme.colorScheme.surface
    return remember(surface) {
        GlassStyle.clear.then {
            shape(ContinuousRoundedCornerShape(CapsuleCornerPercent))
            tint(surface.copy(alpha = SelectionFrostAlpha))
            fallbackColor(surface.copy(alpha = FallbackAlpha))
            // clear 同样继承了 Black @ 58% 的描边。它在 Dock 内部叠着，
            // 若不覆盖，胶囊会比 Dock 多一圈更深的黑边，看起来像「胶囊陷进去了」
            edgeOutline(
                color = DockEdgeOutlineColor,
                width = DockEdgeOutlineWidth,
                topAndBottomStrength = DockEdgeOutlineTopBottomStrength,
            )
            edgeShadow(Color.Transparent)
        }
    }
}
