package com.filmto.app.feature.home.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.domain.model.HomeSummary

/** 统计条最小高度（§10 区块 3）。这是下限，字体放大时允许更高。 */
private val StatBarMinHeight = 72.dp

/**
 * 首页统计条（DESIGN_BASELINE §10 区块 3）。
 *
 * 三个数字都取实时查询结果，**为 0 时显示 0 而不是隐藏该项**：
 * 隐藏会让空库用户的统计条塌缩成一个空壳，反而更像故障。
 *
 * 右侧的 `chevron` 暂不绘制：目标页（档案概览）还没定义，
 * 画了就是一个点了没反应的假可点区域（DESIGN_BASELINE §11 R3）。
 */
@Composable
fun HomeStatsBar(
    summary: HomeSummary,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(
        R.string.home_stats_a11y,
        summary.shotRollCount,
        summary.photoCount,
        summary.cameraCount,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            // 合并为一个无障碍节点：读屏逐项念三个孤立数字没有意义
            .semantics(mergeDescendants = true) { contentDescription = description },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        // 白卡 (#FFFFFF) 与页面底 (#FAFAFA) 只差 2% 亮度，纯靠阴影分层在真机上常常看不见；
        // 补一道 1dp Hairline 让边界成立，也与 Dock 用同一套「描边 + 阴影」语言
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                // 不用固定 height：大字体（fontScale ≥ 1.5）下数值 + 标签会超出 72dp 被裁掉。
                // 72dp 是下限而不是上限，内容高就让它长高。
                .heightIn(min = StatBarMinHeight)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_tab_film),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatCell(
                value = summary.shotRollCount,
                label = stringResource(R.string.home_stat_rolls),
                modifier = Modifier.weight(1f),
            )
            StatDivider()
            StatCell(
                value = summary.photoCount,
                label = stringResource(R.string.home_stat_photos),
                modifier = Modifier.weight(1f),
            )
            StatDivider()
            StatCell(
                value = summary.cameraCount,
                label = stringResource(R.string.home_stat_cameras),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatCell(
    value: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = value.toString(),
            // 表格数字（tnum）：数值变化时宽度不变，三个数字不会左右跳动。
            // 不用 Monospace——19sp 的等宽字体在中文界面里字距过松，像终端输出；
            // tnum 只固定数字宽度，中文字形仍走 SansSerif。
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            modifier = Modifier.padding(top = 2.dp),
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 1dp 竖分隔，高度只取单元格的一半，避免顶满显得局促。 */
@Composable
private fun StatDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(1.dp)
            .height(28.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}
