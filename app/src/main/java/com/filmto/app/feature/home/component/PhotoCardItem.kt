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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.core.ui.theme.MediaBadgeScrim
import com.filmto.app.core.ui.theme.MediaInk
import com.filmto.app.core.ui.theme.MediaInkDim
import com.filmto.app.core.ui.theme.MediaScrimBottom
import com.filmto.app.domain.model.PhotoCard
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 首页照片卡片（DESIGN_BASELINE §5 / §5.1）。
 *
 * 三个关键实现约定：
 * 1. **卡片自身不旋转**。倾斜由整个瀑布流容器统一旋转完成（见 `HomeScreen.PhotoGrid`），
 *    卡片如果自己再转一次，两列就会歪成两个方向、看起来像没对齐。
 *    斜向命中区由容器的 `graphicsLayer` 反变换处理，本组件不需要关心。
 * 2. **渐变不透明度是下限不是审美选择**：白字压在雪景/白墙上只能靠遮罩保证可读
 *    （§11 R1）。要动 0.72 这个值，必须先在亮样张上测过对比度。
 * 3. **没有文字就不画渐变**：渐变存在的唯一目的是让文字可读。当前导入链路尚未读取
 *    EXIF、也没有胶卷关联，卡片上常常一个字都没有——此时仍压一层 72% 黑，
 *    等于无理由地毁掉照片下半部的影调（§5.1 修订）。
 */
@Composable
fun PhotoCardItem(
    card: PhotoCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    // 格式化器随语言环境重建：写成文件级常量会在切换语言后继续用旧 Locale（lint: ConstantLocale）
    val locale = LocalConfiguration.current.locales[0]
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("yyyy.MM.dd", locale) }

    // 文字内容先算出来，因为「画不画渐变」与「读屏念什么」都取决于它是否为空
    val filmLabel = card.filmStockLabel?.takeIf { it.isNotBlank() }
    val dateText = formatShotAt(card.shotAt, dateFormatter)
    val locationText = card.locationText?.takeIf { it.isNotBlank() }
    val metaText = when {
        dateText != null && locationText != null ->
            stringResource(R.string.home_card_date_location, dateText, locationText)

        else -> dateText ?: locationText
    }

    val hasText = filmLabel != null || metaText != null
    val frameNo = card.frameNo

    // 读屏文案在这里拼好，父节点只挂一个描述；拼成一句话而不是三个节点，是为了避免三次停顿
    val frameDescription = frameNo?.let { stringResource(R.string.home_card_frame_badge_a11y, it) }
    val fallbackDescription = stringResource(R.string.home_card_a11y_fallback)
    val description = listOfNotNull(filmLabel, metaText, frameDescription)
        .joinToString("，")
        .ifBlank { fallbackDescription }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(card.aspectRatio)
            // 合并子节点：否则读屏会先念型号、再念日期、再念角标，三次停顿
            .semantics(mergeDescendants = true) {
                contentDescription = description
            }
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 阴影色比默认黑更淡：实体照片的投影是大而淡的，默认 0xFF000000 的
                // spot 阴影在白色底上会压出一圈脏灰边（D24 视觉校准）
                .shadow(
                    elevation = 6.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = CardShadowAmbient,
                    spotColor = CardShadowSpot,
                )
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

            if (hasText) {
                // 底部渐变：从 45% 高度起透明，到卡片底部达到 0.72 不透明
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.45f to MediaScrimBottom.copy(alpha = 0f),
                                    1f to MediaScrimBottom,
                                ),
                            ),
                        ),
                )

                TextOverlay(
                    filmLabel = filmLabel,
                    metaText = metaText,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                )
            }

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
 * 颜色取媒体层 token 而非 `colorScheme.onSurface`：这里有照片作背景，
 * 必须与主题无关地保持「深底白字」，跟着主题走会在浅色主题下变成黑字压暗照片。
 */
@Composable
private fun TextOverlay(
    filmLabel: String?,
    metaText: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        filmLabel?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MediaInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        metaText?.let { text ->
            Text(
                modifier = Modifier.padding(top = 2.dp),
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MediaInkDim,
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
 * 因为「要不要显示」是业务规则，属于上层决策。
 *
 * 角标本身不挂 `contentDescription`：整个卡片的读屏文案已在父节点合并，
 * 这里再挂一次会导致「第 12 帧」被念两遍。
 */
@Composable
private fun FrameBadge(
    frameNo: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(24.dp)
            .background(
                color = MediaBadgeScrim,
                shape = RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 胶片画幅的抽象符号（一个小方框），代替「第 N 帧」三个字
        Canvas(modifier = Modifier.size(11.dp)) {
            val stroke = 1.dp.toPx()
            drawRoundRect(
                color = MediaInk,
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
            color = MediaInk,
        )
    }
}

/**
 * 拍摄日期格式化：`2026.11.20`。
 *
 * 用点分隔而不是斜杠：斜杠在中文语境里更像分数或路径分隔符。
 * 时区取设备当前时区，不存 UTC 展示——用户看到的是「那天几点拍的」。
 */
private fun formatShotAt(epochMillis: Long?, formatter: DateTimeFormatter): String? =
    epochMillis?.let {
        Instant.ofEpochMilli(it)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }
