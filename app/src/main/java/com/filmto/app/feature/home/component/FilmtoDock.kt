package com.filmto.app.feature.home.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.glass.rememberDockGlassStyle
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.core.ui.theme.GlassEdgeFade
import com.filmto.app.core.ui.theme.GlassEdgeHighlight
import com.filmto.app.feature.home.HomeTab
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur

/** Dock 高度，同时被首页内容区的底部留白引用，避免两处写不同数值导致遮挡。 */
val DockHeight = 64.dp

/** Dock 距底部安全区的间距（DESIGN_BASELINE §6）。 */
val DockMargin = 12.dp

/** Dock 的三个入口（D17）。 */
private data class DockEntry(
    val tab: HomeTab,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val labelRes: Int,
)

private val dockEntries = listOf(
    DockEntry(HomeTab.HOME, R.drawable.ic_tab_home, R.string.home_tab_home),
    DockEntry(HomeTab.FILM, R.drawable.ic_tab_film, R.string.home_tab_film),
    DockEntry(HomeTab.MORE, R.drawable.ic_tab_more, R.string.home_tab_more),
)

/**
 * 悬浮 Dock（DESIGN_BASELINE §6）。
 *
 * 材质由 [glassBackdrop] 决定：
 * - 传入 `HazeState`：真毛玻璃（Haze 2.2.0，模糊 30dp + 白霜 86%）。调用方必须同时把
 *   滚动内容标记为 `hazeSource`，否则采样源为空，Dock 会变成一块纯白板。
 * - 传 `null`：实心 `surface`。用于 @Preview 和后续没有滚动内容的页面。
 *
 * **不要在没有模糊的情况下用半透明**（UI_REVIEW P0-4）：照片会从底下透出 8%，
 * 观感不是玻璃而是「渲染串了」。半透明只在背后有模糊把内容打散时才成立。
 *
 * Android 11 及以下没有模糊：Haze 会走 [com.filmto.app.core.ui.glass.rememberDockGlassStyle]
 * 里的 `fallbackColorEffect`（98% 白），视觉上等价于实心 + 描边。
 */
@Composable
fun FilmtoDock(
    selected: HomeTab,
    onSelect: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
    glassBackdrop: HazeState? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val glassStyle = rememberDockGlassStyle()

    // 有采样源才上模糊；否则退回实心。两者都不需要调用方再额外画背景。
    val surfaceModifier = if (glassBackdrop != null) {
        Modifier.hazeBlur(
            input = HazeInput.Backdrop(glassBackdrop),
            style = glassStyle,
        )
    } else {
        Modifier.background(MaterialTheme.colorScheme.surface)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(DockHeight)
            // 投影用 ambient + spot 两层淡色：默认纯黑的 8dp 阴影会在白地板上压出一圈灰，
            // 看起来像"贴了一张白卡"，而不是"浮在最上面的一层玻璃"（D24）
            .shadow(
                elevation = 12.dp,
                shape = shape,
                clip = false,
                ambientColor = CardShadowAmbient,
                spotColor = CardShadowSpot,
            )
            // clip 必须在 hazeBlur 之前：模糊只在胶囊形状内可见，否则会画成矩形
            .clip(shape)
            .then(surfaceModifier)
            // 边缘高光：一道顶白底透的 1dp 描边。玻璃的存在感主要来自边缘而不是填充色，
            // 用统一的 outlineVariant 会把玻璃画成"白色圆角卡片"
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(GlassEdgeHighlight, GlassEdgeFade),
                ),
                shape = shape,
            )
            .padding(horizontal = 6.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dockEntries.forEach { entry ->
            DockTab(
                entry = entry,
                selected = entry.tab == selected,
                onClick = { onSelect(entry.tab) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DockTab(
    entry: DockEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 选中用主文字色，未选中用次级文字色 #6E6E6E。
    //
    // 这里不用 §6 原写的 InkTertiary(#9A9A9A)：它在白底上只有 2.8:1，
    // 12sp 的导航文字低于 4.5:1 就属于不可读级别；此时若再叠 55% alpha
    // 会掉到 1.95:1，等于把未选中的入口做成了装饰。
    // InkSecondary 在白底 5.1:1，白色胶囊底等价，达标。
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = entry.iconRes),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = contentColor,
        )
        Text(
            modifier = Modifier.padding(top = 3.dp),
            text = stringResource(entry.labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = contentColor,
        )
    }
}
