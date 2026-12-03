package com.filmto.app.feature.home.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.feature.home.HomeTab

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
 * **模糊暂未实现**：Compose 没有公开的"背景模糊"能力，真毛玻璃需要第三方库
 * （haze 之类）或 `RenderEffect` 手动合成，当前用 92% 不透明 + 1dp 描边达到同一层级感
 * ——这正是文档里为 API < 31 准备的降级形态。引入模糊前必须先过 §11 R2 的帧率实测。
 */
@Composable
fun FilmtoDock(
    selected: HomeTab,
    onSelect: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(percent = 50)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(DockHeight)
            .shadow(elevation = 8.dp, shape = shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
            .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = shape)
            .padding(horizontal = 4.dp)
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
    // 选中用实心深墨 + 主文字色，未选中降到三级文字色；不用彩色强调（D01）
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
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
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = entry.iconRes),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = contentColor,
        )
        Text(
            modifier = Modifier.padding(top = 2.dp),
            text = stringResource(entry.labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = contentColor,
        )
    }
}
