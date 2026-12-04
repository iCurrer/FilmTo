package com.filmto.app.feature.home.component

import androidx.compose.foundation.Image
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.domain.model.HomeSummary

/**
 * 统计条最小高度（DESIGN_BASELINE §10 区块 3）。
 *
 * 从 72dp 收到 68dp（D24）：卡片内的内容只有一行 22sp 数字 + 一行 11sp 标签，
 * 72dp 的内高会留下 12dp 以上的上下死白，让卡片在首屏显得比标题区还重。
 * 这仍然是**下限**——大字体（fontScale ≥ 1.5）时允许长高，不用固定 height。
 */
private val StatBarMinHeight = 68.dp

/**
 * 统计条的白霜（D36：顶栏改成渐变玻璃后，这张卡也必须跟着变成半透明）。
 *
 * ## 为什么不能继续用 100% 实心
 *
 * 顶栏现在是一块从「实白」渐变到「完全透明」的玻璃，统计条正好落在退场段上
 * （约占顶栏高度的 0.5–0.9）。如果它仍是 `Surface(#FFFFFF)` 实心，就会在渐变中间
 * 横插一块纯白卡片——用户看到的不是「一整块渐变顶栏」，而是「白卡压在渐变上」，
 * 顶栏的渐变被它截断。
 *
 * ## 0.90 是下限，不是审美取值
 *
 * 统计条背后是「顶栏的模糊结果」，最坏情况是纯黑照片。按顶栏白霜在该位置
 * 约剩 0.5 估算：
 *
 * | 统计条白霜 | 合成后 | `onSurfaceVariant` `#5C5C5C` 对比度 |
 * | --- | --- | --- |
 * | 0.82 | `#EBEBEB` | 5.31:1 ✓ |
 * | **0.90** | **`#F2F2F2`** | **5.74:1 ✓** |
 * | 1.00 | `#FFFFFF` | 6.34:1 ✓ |
 *
 * 11sp 的 `labelSmall` 按 WCAG AA 小字标准要 ≥ 4.5:1。0.90 留了 1.24 的安全余量，
 * 再往下（0.85）就开始逼近、且会明显看到「卡片里透出一块照片的暗部」。
 *
 * **注意**：这个值只在顶栏玻璃正常工作时有意义。降级态（无模糊）顶栏是 98% 白，
 * 统计条 0.90 叠上去合成几乎等于纯白，视觉上退化成实心卡——可以接受。
 */
private const val StatsFrostAlpha = 0.90f

/**
 * 首页统计条（DESIGN_BASELINE §10 区块 3）。
 *
 * 三个数字都取实时查询结果，**为 0 时显示 0 而不是隐藏该项**：
 * 隐藏会让空库用户的统计条塌缩成一个空壳，反而更像故障。
 *
 * 视觉重量（D24）：去掉 1dp 描边，改用"大而淡"的投影。
 * 白卡在 `#FAFAFA` 上只有 1.04:1 的对比，描边确实能让边界成立，但描边 + 阴影同时上，
 * 会让它看起来像"管理后台的表单卡片"。现在边界靠光影，不靠线。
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
    val shape = RoundedCornerShape(18.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            // 合并为一个无障碍节点：读屏逐项念三个孤立数字没有意义
            .semantics(mergeDescendants = true) { contentDescription = description }
            // 用自绘投影而不是 Surface 的 shadowElevation：后者只有一层黑色，
            // 在白底上边界会发灰；分成 ambient + spot 两层才像纸片投下的影
            .shadow(
                elevation = 8.dp,
                shape = shape,
                clip = false,
                ambientColor = CardShadowAmbient,
                spotColor = CardShadowSpot,
            ),
        shape = shape,
        // 半透明白霜而不是实心 surface：顶栏是渐变玻璃，实心卡会把渐变截断（D36）
        color = MaterialTheme.colorScheme.surface.copy(alpha = StatsFrostAlpha),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = StatBarMinHeight)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 用 Image 而不是 Icon：Icon 会把整枚图形染成单色，多档灰的体积感会丢
            Image(
                painter = painterResource(id = R.drawable.ic_film_canister),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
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
            // 数字用 headlineSmall（22/30）而不是 titleLarge（19/26）：设计稿里这三个数字
            // 是首屏的第二视觉层级，19sp 和正文拉不开。tnum 让数值变化时宽度不变
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            modifier = Modifier.padding(top = 1.dp),
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 1dp 竖分隔，高度 26dp：比单元格略矮，避免顶满显得局促。 */
@Composable
private fun StatDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(1.dp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}
