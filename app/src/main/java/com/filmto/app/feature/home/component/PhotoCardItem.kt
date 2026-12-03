package com.filmto.app.feature.home.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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

/** 相纸白边宽度。设为 0.dp 即退回「无边框满版」样式，一个常量可切。 */
private val PrintBorder = 4.dp

/** 相纸外框圆角。8dp：够圆润，但不至于像商品卡片。 */
private val PlateShape = RoundedCornerShape(8.dp)

/** 画面自身圆角。必须小于外框，否则白边会在四角被吃掉。 */
private val PrintShape = RoundedCornerShape(4.dp)

/**
 * 首页照片卡（DESIGN_BASELINE §5）。
 *
 * ## 尺寸由父级决定，本组件不自己定比例
 *
 * 拼贴布局按**旋转后包围盒**反解出未旋转尺寸（见 `CollageGeometry`），
 * 再用固定约束 measure 本组件。所以这里不能写 `fillMaxWidth().aspectRatio(...)`：
 * 那会让卡片大小重新由图片比例决定，几何层算好的包围盒当场作废，相邻照片开始互相压。
 * 组件只负责填满交给它的那个盒子。
 *
 * ## 旋转由父级施加
 *
 * 倾角是每张照片自己的姿态，挂在父级的 `graphicsLayer` 上；本组件内部不做旋转。
 * 点击命中由 Compose 的坐标逆变换处理，倾斜后依然准确。
 *
 * ## 视觉
 *
 * 「白边相纸 + 原色照片 + 底部叠字」三段：白边给出实体照片的物理感，
 * 画面保持原色不做任何滤镜，文字压在底部渐变上保证可读。
 *
 * **照片不裁切（D26）**：容器比例由 `CollageGeometry` 按原图比例反解，图片用 `Fit` 落进去。
 * 一张 3:2 的横片就是 3:2，一张 6×6 的方片就是方的——胶片档案的意义在于「这一帧本来是什么」，
 * 为凑整齐的网格去改画幅，等于把原始信息当噪音处理掉。
 *
 * ## 三个不能省的保护
 *
 * 1. **渐变只在有文字时画**：渐变存在的唯一目的是让白字可读。当前导入链路尚未关联胶卷，
 *    卡片常常一个字都没有，此时仍压一层 72% 黑，等于无理由毁掉照片下半部的影调。
 * 2. **渐变不透明度是下限不是审美**：白字压在雪景/白墙上只能靠遮罩保证可读（§11 R1）。
 *    要动 0.72 这个值，必须先在亮样张上测过对比度。
 * 3. **读屏合并**：不合并会先念型号、再念日期、再念角标，三次停顿。
 */
@Composable
fun PhotoCardItem(
    card: PhotoCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

    // 读屏文案在这里拼好，父节点只挂一个描述
    val frameDescription = frameNo?.let { stringResource(R.string.home_card_frame_badge_a11y, it) }
    val fallbackDescription = stringResource(R.string.home_card_a11y_fallback)
    val description = listOfNotNull(filmLabel, metaText, frameDescription)
        .joinToString("，")
        .ifBlank { fallbackDescription }

    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics(mergeDescendants = true) {
                contentDescription = description
            }
            .clickable(onClick = onClick),
    ) {
        // 相纸：白底 + 柔和双层投影。阴影色比默认黑更淡，纯黑 spot 在白底上会压出脏灰边
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(
                    elevation = 6.dp,
                    shape = PlateShape,
                    clip = false,
                    ambientColor = CardShadowAmbient,
                    spotColor = CardShadowSpot,
                )
                .clip(PlateShape)
                .background(MaterialTheme.colorScheme.surface),
        ) {
            // 画面：白边之内，圆角更小
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(PrintBorder)
                    .clip(PrintShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (card.thumbnailPath.isNotBlank()) {
                    AsyncImage(
                        model = File(card.thumbnailPath),
                        contentDescription = null,
                        // 原画幅（D26）：容器比例由原图比例反解而来，两者严格一致，
                        // 因此 Fit 的结果就是「填满且不裁一丝」——Crop 在这里虽然视觉相同，
                        // 但一旦哪天上游比例算错，Crop 会静默裁掉照片，Fit 只会留白。
                        // 宁可露出问题，也不要悄悄吃掉画面。
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (hasText) {
                    // 底部渐变：从 45% 高度起透明，到画面底边达到 0.72 不透明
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
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    )
                }

                if (frameNo != null) {
                    FrameBadge(
                        frameNo = frameNo,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 10.dp),
                    )
                }
            }
        }
    }
}

/**
 * 画面左下角的两行文字。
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
