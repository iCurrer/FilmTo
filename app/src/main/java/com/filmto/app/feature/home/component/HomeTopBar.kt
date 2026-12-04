package com.filmto.app.feature.home.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.filmto.app.core.ui.glass.rememberTopBarBlurStyle
import com.filmto.app.domain.model.HomeSummary
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * 首页顶部浮层（D36）。
 *
 * ## 它为什么是浮层而不是 Column 的第一个元素
 *
 * 改造前 `HomeHeader` / `HomeStatsBar` / 照片墙是同一个 `Column` 的**三个兄弟节点**，
 * 照片墙的可用高度 = 屏幕高度 − 顶栏高度。后果是照片**永远滚不到标题后面**：
 * 一往下滚，照片在统计条下沿就被裁掉了。所以「标题区实白、越往下越透明的模糊」
 * 光加渐变是画不出来的——底下根本没东西可透。
 *
 * 改成浮层后：内容层铺满整屏，顶栏盖在上面，照片从顶栏底下穿过去并被糊掉。
 *
 * ## 三层叠加
 *
 * | 层 | 内容 | 说明 |
 * | --- | --- | --- |
 * | 1 | `hazeBlur` | 模糊 + 白色渐变 tint，**渐变和模糊衰减都在这一层里** |
 * | 2 | `Column(statusBarsPadding)` | 标题区 + 统计条，不吃任何背景色 |
 *
 * 没有第三层「白色遮罩」——`HazeColorEffect.tint` 接受 `Brush`，渐变直接写在玻璃里。
 * 多一个 `Box` 叠白渐变会导致遮罩边缘与模糊边缘错位，出现一条比周围更白的细带。
 *
 * ## 高度为什么要测
 *
 * 顶栏高度是 wrap content 的：`fontScale 2.0` 时统计条会从 68dp 涨到 90dp 以上。
 * 而 [rememberTopBarBlurStyle] 的 `progressive` 需要像素高度，内容层的顶部让位也需要它。
 * 所以用 `onSizeChanged` 测出来，一条数据供两处使用。
 *
 * 用 `onSizeChanged` 而不是 `SubcomposeLayout`：SubcomposeLayout 会阻止跳过，
 * 每次重组都重新 subcompose 一遍顶栏内容，而这里的内容（两个 IconButton + 一张卡）
 * 虽然不重，但没必要为它放弃跳过。
 *
 * ## 触摸
 *
 * 浮层**不拦截**触摸。在标题区或统计卡之间的空白上拖动，事件会穿透到下面的
 * 照片墙——沉浸模式下这是想要的（用户在顶部也能推画布）。代价是标题区的空白
 * 在普通模式下也能滚动列表，与 iOS 导航栏「吃掉手势」不同。真机若觉得别扭，
 * 在这里挂一个空 `pointerInput` 消费 down 即可，但那样顶部会变成死区。
 *
 * @param summary 为 null 时不画统计条（载入中 / 失败态没有数据）。顶栏会自己变矮，
 *   内容层的让位跟着变，不需要额外传标志
 * @param glassBackdrop 照片墙注册的采样源
 * @param heightPx 顶栏实测高度（像素，**含**状态栏 inset），首帧为 0
 * @param onHeightChanged 测到新高度时上报，供内容层做顶部让位
 */
@Composable
fun HomeTopBar(
    summary: HomeSummary?,
    glassBackdrop: HazeState,
    heightPx: Int,
    onHeightChanged: (Int) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val blurStyle = rememberTopBarBlurStyle(heightPx)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightChanged(it.height) },
    ) {
        // 玻璃层不参与尺寸计算：Box 的高度由下面的 Column 决定，
        // matchParentSize 让它跟随，避免「玻璃层撑高 —— 内容层让位变多」的循环
        Box(
            modifier = Modifier
                .matchParentSize()
                .hazeBlur(
                    input = HazeInput.Backdrop(glassBackdrop),
                    style = blurStyle,
                    // Balanced 而不是 Quality：顶栏在屏幕上常驻，且照片滚动时
                    // 它每一帧都要重新采样。Quality 在这块面积上换不来可感知的画质
                    performanceMode = HazePerformanceMode.Balanced,
                ),
        )

        Column(modifier = Modifier.statusBarsPadding()) {
            HomeHeader(
                onSearchClick = onSearchClick,
                onSettingsClick = onSettingsClick,
            )
            if (summary != null) {
                HomeStatsBar(
                    summary = summary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                )
            }
        }
    }
}
