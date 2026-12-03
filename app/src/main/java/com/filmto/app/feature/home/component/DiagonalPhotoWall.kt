package com.filmto.app.feature.home.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.filmto.app.core.ui.layout.CollagePhoto
import com.filmto.app.core.ui.layout.computeCollageGroup
import com.filmto.app.domain.model.PhotoCard

/**
 * 照片墙左右页边距。10dp：拼贴是靠"照片几乎贴到屏幕边"才读得出实体感的，
 * 12dp 的呼吸感在这里反而变成"照片被框住了"，而且这 4dp 是从照片宽度里扣的。
 */
private val WallPagePadding = 10.dp

/** 组间距。组内照片的旋转外扩已经含在组高里，这里是纯粹的视觉留白。 */
private val GroupGap = 10.dp

/**
 * 平板 / 折叠屏展开时的宽度上限。
 *
 * 拼贴的节奏依赖「一屏内两张照片的相对关系」，宽度放到 900dp 时一组照片宽到 400dp 以上，
 * 读起来是两个并排的海报而不是照片墙。超宽屏居中并限宽，不做更多列。
 */
private val MaxWallWidth = 560.dp

/** 每组照片数。2 是拼贴的最小关系单元：一张斜、一张正，才有错落。 */
private const val GROUP_SIZE = 2

/**
 * 斜向摄影拼贴照片墙（D25）。
 *
 * 与旧瀑布流的根本差别：**位置是算出来的，不是网格分配的**。
 * 旧实现用 `LazyVerticalStaggeredGrid`，卡片 x 由列号决定、列宽全局固定，
 * 接缝是一条垂直直线，倾角只在绘制阶段起作用——于是永远读成「竖直网格 + 歪卡片」。
 *
 * 这里用 `LazyColumn` 承载「照片组」，每组交给自定义 [Layout] 摆放：
 * 组级参数（横向漂移、接缝位置、纵向错位）由组序号驱动，照片级参数（倾角、比例）
 * 由 `photoId` 驱动。几何计算全部在 [computeCollageGroup] 里，是纯函数且有单测。
 *
 * 性能：只有 2 个 child 的自定义 Layout，measure 是常数级；
 * 旋转是 `graphicsLayer` 的绘制变换，滚动时不做重新测量。图片解码交给 Coil 按控件尺寸降采样。
 *
 * @param contentBottomPadding 必须 ≥ Dock 高度 + 导航区，否则最后一张照片会被 Dock 压住
 */
@Composable
fun DiagonalPhotoWall(
    cards: List<PhotoCard>,
    contentBottomPadding: Dp,
    onPhotoClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // chunked 的结果只随列表变化重算；滚动不触发
    val groups = remember(cards) { cards.chunked(GROUP_SIZE) }

    BoxWithConstraints(
        modifier = modifier.clipToBounds(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val wallWidth = minOf(maxWidth, MaxWallWidth)
        val availableWidthDp = (wallWidth - WallPagePadding * 2).value

        LazyColumn(
            modifier = Modifier
                .width(wallWidth)
                .fillMaxHeight(),
            contentPadding = PaddingValues(
                start = WallPagePadding,
                end = WallPagePadding,
                top = 8.dp,
                bottom = contentBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            itemsIndexed(
                items = groups,
                // key 用组内第一张的 id：一张照片只属于一组，因此唯一
                key = { _, group -> group.first().id },
            ) { index, group ->
                CollageRow(
                    groupIndex = index,
                    cards = group,
                    availableWidthDp = availableWidthDp,
                    onPhotoClick = onPhotoClick,
                )
            }
        }
    }
}

/**
 * 一组照片：按 [computeCollageGroup] 给出的包围盒落位，卡片自身只负责旋转。
 *
 * 摆放的关键是「包围盒 → 未旋转卡片」的反推：
 * 几何层给出的是旋转后包围盒的左上角与宽高，而 measure 出来的尺寸是未旋转的，
 * 所以要把卡片在其包围盒内居中，旋转后的可见角才落在预定位置上。
 */
@Composable
private fun CollageRow(
    groupIndex: Int,
    cards: List<PhotoCard>,
    availableWidthDp: Float,
    onPhotoClick: (Long) -> Unit,
) {
    val layout = remember(groupIndex, availableWidthDp, cards) {
        computeCollageGroup(
            groupIndex = groupIndex,
            photos = cards.map { CollagePhoto(photoId = it.id, rawAspectRatio = it.rawAspectRatio) },
            availableWidthDp = availableWidthDp,
        )
    }

    Layout(
        content = {
            layout.slots.forEach { slot ->
                val card = cards.firstOrNull { it.id == slot.photoId } ?: return@forEach
                PhotoCardItem(
                    card = card,
                    onClick = { onPhotoClick(card.id) },
                    modifier = Modifier
                        .zIndex(slot.zIndex)
                        .graphicsLayer { rotationZ = slot.rotationDegrees },
                )
            }
        },
    ) { measurables, constraints ->
        val heightPx = layout.heightDp.dp.roundToPx()
        layout(constraints.maxWidth, heightPx) {
            measurables.forEachIndexed { i, measurable ->
                val slot = layout.slots[i]
                val cardWidthPx = slot.widthDp.dp.roundToPx()
                val cardHeightPx = slot.heightDp.dp.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(cardWidthPx, cardHeightPx))
                val x = slot.xDp.dp.roundToPx() +
                    (slot.rotatedWidthDp.dp.roundToPx() - cardWidthPx) / 2
                val y = slot.yDp.dp.roundToPx() +
                    (slot.rotatedHeightDp.dp.roundToPx() - cardHeightPx) / 2
                placeable.place(x, y)
            }
        }
    }
}
