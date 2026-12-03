package com.filmto.app.feature.home.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.domain.model.PhotoCard
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 首页照片卡片（DESIGN_BASELINE §5 / §5.1）。
 *
 * 两个关键实现约定：
 * 1. **旋转只作用于绘制层**：`clickable` 挂在外层未旋转的 Box 上，旋转放在内层
 *    `graphicsLayer`。若把 clickable 放在旋转层，命中区域会跟着倾斜，
 *    相邻卡片在斜角处会互相抢点击。
 * 2. **渐变不透明度是下限不是审美选择**：白字压在雪景/白墙上只能靠遮罩保证可读
 *    （§11 R1）。要动 0.72 这个值，必须先在亮样张上测过对比度。
 */
@Composable
fun PhotoCardItem(
    card: PhotoCard,
    rotationDegrees: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    // 格式化器随语言环境重建：写成文件级常量会在切换语言后继续用旧 Locale（lint: ConstantLocale）
    val locale = LocalConfiguration.current.locales[0]
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("yyyy.MM.dd", locale) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(card.aspectRatio)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotationDegrees }
                .shadow(elevation = 4.dp, shape = shape, clip = false)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (card.thumbnailPath.isNotBlank()) {
                AsyncImage(
                    model = File(card.thumbnailPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 底部渐变：从 45% 高度起透明，到卡片底部达到 0.72 不透明
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.45f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.72f),
                            ),
                        ),
                    ),
            )

            TextOverlay(
                card = card,
                dateFormatter = dateFormatter,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            )

            val frameNo = card.frameNo
            if (frameNo != null) {
                FrameBadge(
                    frameNo = frameNo,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp),
                )
            }
        }
    }
}

/**
 * 卡片左下角的两行文字。
 *
 * 颜色固定为白色而非 `colorScheme.onSurface`：这里有照片作背景，
 * 必须与主题无关地保持"深底白字"，跟着主题走会在浅色主题下变成黑字压暗照片。
 */
@Composable
private fun TextOverlay(
    card: PhotoCard,
    dateFormatter: DateTimeFormatter,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        card.filmStockLabel?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val dateText = formatShotAt(card.shotAt, dateFormatter)
        val locationText = card.locationText?.takeIf { it.isNotBlank() }
        val metaText = when {
            dateText != null && locationText != null ->
                stringResource(R.string.home_card_date_location, dateText, locationText)

            else -> dateText ?: locationText
        }
        metaText?.let {
            Text(
                modifier = Modifier.padding(top = 2.dp),
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 帧号角标（D18）。
 *
 * 只在照片已关联胶卷且帧号非空时由调用方渲染；本组件不做判空，
 * 因为"要不要显示"是业务规则，属于上层决策。
 */
@Composable
private fun FrameBadge(
    frameNo: Int,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.home_card_frame_badge_a11y, frameNo)
    Row(
        modifier = modifier
            .height(24.dp)
            .background(
                color = Color.Black.copy(alpha = 0.35f),
                shape = RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(
            modifier = Modifier
                .size(11.dp)
                // 角标需要朗读"第 N 帧"，把描述挂在图标上，避免读屏只念一个数字
                .semantics { contentDescription = description },
        ) {
            val stroke = 1.dp.toPx()
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
                style = Stroke(width = stroke),
            )
        }
        Text(
            modifier = Modifier.padding(start = 4.dp),
            text = frameNo.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

/**
 * 拍摄日期格式化：`2026.11.20`。
 *
 * 用点分隔而不是斜杠：斜杠在中文语境里更像分数或路径分隔符。
 * 时区取设备当前时区，不存 UTC 展示——用户看到的是"那天几点拍的"。
 */
private fun formatShotAt(epochMillis: Long?, formatter: DateTimeFormatter): String? =
    epochMillis?.let {
        Instant.ofEpochMilli(it)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }
