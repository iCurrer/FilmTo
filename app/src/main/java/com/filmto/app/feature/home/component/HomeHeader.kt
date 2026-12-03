package com.filmto.app.feature.home.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filmto.app.R

/**
 * 首页标题区（DESIGN_BASELINE §10 区块 2）。
 *
 * 标题用应用名 Filmto 而不是功能名：这是应用首页，不是"照片列表页"，
 * 标题承担品牌识别而非当前页面说明。
 */
@Composable
fun HomeHeader(
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 右侧少留 8dp：IconButton 自带 12dp 内间距，视觉上才能与 16dp 边距对齐。
            // 顶部 4dp：状态栏下方不需要再垫一层空气，标题自己带着字体 ascend 的留白（D24）
            .padding(start = 16.dp, end = 8.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            // 副标题紧贴标题：0dp 间距 + 12sp，层级差靠字号与颜色拉开，
            // 而不是靠空白——空白是这轮要省掉的东西
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 线性（Outlined）而非实心（Filled）：Dock 与页面内所有图标都是 1.5dp 线性，
        // 顶栏用实心会出现「同一屏两套图标语言」（§7）。Outlined 在 material-icons-core
        // 里已存在，不引入 extended 包、不增加包体。
        IconButton(onClick = onSearchClick) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = stringResource(R.string.home_action_search),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(onClick = onSettingsClick) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.home_action_settings),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
