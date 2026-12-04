package com.filmto.app.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.PhotoSearchMatch
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 缩略图圆角。比首页相纸内画面的 4dp 圆：这里是列表索引，不是"照片本身"。 */
private val ThumbShape = RoundedCornerShape(6.dp)

/** 缩略图边长。56dp ≈ 一行三行文字的高度，扫读时视觉重心落在文字上。 */
private val ThumbSize = 56.dp

/** 摘要上限。备注可以写几百字，整段塞进副标题会把后面几行挤下去。 */
private const val EXCERPT_MAX = 24

/**
 * 一条搜索结果。
 *
 * ## 这里反而显示胶卷与帧号（与 D48 不矛盾）
 *
 * D48 把胶卷名与帧号从**首页卡片**上摘掉了，理由是它们压在照片上、遮掉了画面。
 * 搜索页看的是**定位依据**：用户输入关键词就是为了找到"那一卷的第几张"，
 * 胶卷与帧号在这里恰恰是最有效的确认信息。所以它们出现在照片**旁边**的文字区，
 * 而不是压在缩略图上——同一个信息放在哪里，由这一屏的用途决定。
 *
 * ## 副标题先说"为什么这条被搜到"
 *
 * 用户搜「外滩」却看到一条标题写着「雨后」，如果不说明"命中在备注"，
 * 他会怀疑搜索返回了不相关的东西。命中字段优先于日期与地点。
 */
@Composable
fun PhotoSearchResultRow(
    hit: PhotoSearchHit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("yyyy.MM.dd", locale) }

    val title = hit.title?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.search_untitled)
    val subtitle = subtitleFor(hit, dateFormatter)
    val rollLine = rollLineFor(hit)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            // 整行合并成一条读屏描述：标题/命中字段/胶卷帧号是同一张照片的三段信息，
            // 分开念会让用户以为这一行里有三个可点的东西
            .clearAndSetSemantics {
                contentDescription = listOfNotNull(title, subtitle, rollLine).joinToString("，")
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(ThumbSize)
                .clip(ThumbShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (hit.thumbnailPath.isNotBlank()) {
                AsyncImage(
                    model = File(hit.thumbnailPath),
                    contentDescription = null,
                    // 列表缩略图用 Crop：这一格负责"认出是哪张"，不是看构图。
                    // 首页坚持 Fit 是因为那里照片才是主体（D26），这里照片是索引
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(
                    modifier = Modifier.padding(top = 2.dp),
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            rollLine?.let {
                Text(
                    modifier = Modifier.padding(top = 2.dp),
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 副标题：命中字段优先，其次日期 · 地点。
 *
 * `OTHER` 是"只在拼起来的一整串里命中、没有单独一列能指向"的情况（见 `PhotoSearchMapper`），
 * 这时不说命中位置，退回日期/地点，至少让用户能对上"是哪一天拍的"。
 */
@Composable
private fun subtitleFor(hit: PhotoSearchHit, formatter: DateTimeFormatter): String? {
    if (hit.match != PhotoSearchMatch.OTHER) {
        val label = stringResource(
            when (hit.match) {
                PhotoSearchMatch.TITLE -> R.string.search_match_title
                PhotoSearchMatch.NOTE -> R.string.search_match_note
                PhotoSearchMatch.STOCK -> R.string.search_match_stock
                PhotoSearchMatch.LOCATION -> R.string.search_match_location
                PhotoSearchMatch.OTHER -> R.string.search_match_other
            },
        )
        val excerpt = hit.excerpt?.let(::excerptOf).orEmpty()
        if (excerpt.isNotEmpty()) return stringResource(R.string.search_match_label, label, excerpt)
    }

    return listOfNotNull(
        formatShotAt(hit.shotAt, formatter),
        hit.locationText?.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { null }
}

/** 胶卷与帧号一行。两者都没有时返回 null（不画空行）。 */
@Composable
private fun rollLineFor(hit: PhotoSearchHit): String? {
    val stock = hit.stockLabel
    val frame = hit.frameNo
    return when {
        stock != null && frame != null ->
            stringResource(R.string.search_roll_frame, stock, frame)

        stock != null -> stock
        // 只有帧号没有型号在数据上是可能的（卷被删、型号缺失），仍比什么都不显示有用
        frame != null -> stringResource(R.string.home_card_frame_badge_a11y, frame)
        else -> null
    }
}

private fun excerptOf(source: String): String {
    val text = source.trim()
    return if (text.length <= EXCERPT_MAX) text else text.take(EXCERPT_MAX) + "…"
}

private fun formatShotAt(epochMillis: Long?, formatter: DateTimeFormatter): String? =
    epochMillis?.let {
        Instant.ofEpochMilli(it)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }
