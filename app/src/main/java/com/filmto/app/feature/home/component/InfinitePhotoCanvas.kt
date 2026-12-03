package com.filmto.app.feature.home.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.filmto.app.core.ui.layout.CanvasLayout
import com.filmto.app.core.ui.layout.CollageGroup
import com.filmto.app.core.ui.layout.PhotoSlot
import com.filmto.app.core.ui.layout.CollagePhoto
import com.filmto.app.core.ui.layout.computeCanvasLayout
import com.filmto.app.core.ui.layout.computeCanvasMetrics
import com.filmto.app.core.ui.layout.computeCollageGroup
import com.filmto.app.core.ui.layout.visibleGroupIndices
import com.filmto.app.domain.model.PhotoCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 每组照片数。2 是拼贴的最小关系单元：一张斜、一张正，才有错落。 */
private const val GROUP_SIZE = 2

/**
 * 预加载边距（dp）。
 *
 * 半屏：拖动时边缘的组已经组合好，不会在划入瞬间才「长出来」。
 * 一次组合约 6 组 = 12 张，再多就等于把惰性取消（每张图都是真实的解码任务）；
 * 设成 0 又会在快速拖动时看到条目逐个弹出。
 */
private const val OVERSCAN_DP = 300f

/**
 * 超出边界后还能拖多远（相对手指位移的比例）。
 *
 * 0.35 是手感值：再小会像「拖不动」，再大又像「没有边界」。
 * 松手后由 [settleToBounds] 弹回。
 */
private const val OVERSCROLL_RESISTANCE = 0.35f

/**
 * 二维照片画布（D27）。
 *
 * ## 与上一版（单列 `LazyColumn`）的差别
 *
 * 上一版只能上下滚：`LazyColumn` 是单轴的，x 由「一组占满整行」写死。
 * 这里改成一块可按任意方向拖动的画布，组的坐标由
 * [computeCanvasLayout] 二维算出，视口外的组不组合（[visibleGroupIndices]）。
 *
 * **照片尺寸没有牺牲**：每组仍接近一屏宽（视口 × 0.96），画布横向放 2 组，
 * 于是画布 ≈ 2 屏宽，一屏看到一列多一点——靠拖动探索，而不是把照片缩小塞进去。
 *
 * ## 三条必须成立的性质
 *
 * 1. **不伪造内容**：照片是有限的，画布尺寸 = 内容包围盒。拖到边界是橡皮筋回弹，
 *    不循环、不复用图片。档案类 App 里同一张照片出现两次，用户会当成重复导入。
 * 2. **偏移用 px 存**：拖动 delta 是 px，若存 dp 再换算，每次都会舍入，
 *    拖几百下之后位置会「飘」。边界值也换算一次后缓存，不在拖动中反复计算。
 * 3. **可见集合用 `derivedStateOf` 缓存**：拖动时 offset 每帧都变，
 *    但可见组通常几十帧才变一次。不做缓存会让每帧都重组所有卡片。
 *
 * @param contentBottomPadding 画布末尾的让位，保证最后一行能拖到 Dock 上方
 */
@Composable
fun InfinitePhotoCanvas(
    cards: List<PhotoCard>,
    contentBottomPadding: Dp,
    onPhotoClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = remember(cards) { cards.chunked(GROUP_SIZE) }

    // 用 rememberUpdatedState 包一层，再把回调固化成稳定引用：
    // 否则宿主每次重组都会传入新 lambda，卡片的跳过优化全部失效
    val latestOnPhotoClick = rememberUpdatedState(onPhotoClick)
    val clickHandler: (Long) -> Unit = remember { { id -> latestOnPhotoClick.value(id) } }

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()

        // BoxWithConstraintsScope 的接收者在 derivedStateOf 的 lambda 里会丢失，
        // 先取成局部值；这两个值只在约束变化时变，捕获是安全的
        val viewportWidthDp = maxWidth.value
        val viewportHeightDp = maxHeight.value

        val metrics = remember(viewportWidthDp) { computeCanvasMetrics(viewportWidthDp) }

        // 组内落位只依赖「组内容 + 组宽」，与画布位置无关，因此可以缓存
        val groupLayouts: List<CollageGroup> = remember(groups, metrics) {
            groups.mapIndexed { index, group ->
                computeCollageGroup(
                    groupIndex = index,
                    photos = group.map { CollagePhoto(photoId = it.id, rawAspectRatio = it.rawAspectRatio) },
                    availableWidthDp = metrics.groupWidthDp,
                )
            }
        }
        val groupHeights = remember(groupLayouts) { groupLayouts.map { it.heightDp } }

        val canvas: CanvasLayout = remember(groupHeights, metrics, contentBottomPadding) {
            computeCanvasLayout(
                groupHeightsDp = groupHeights,
                metrics = metrics,
                bottomPaddingDp = contentBottomPadding.value,
            )
        }

        var offsetX by rememberSaveable { mutableFloatStateOf(0f) }
        var offsetY by rememberSaveable { mutableFloatStateOf(0f) }

        // 内容不足一屏时也要能往上拖一小段，让最后一组离开 Dock
        val contentHeight = maxOf(canvas.canvasHeightDp, viewportHeightDp + contentBottomPadding.value)
        val maxOffsetX = with(density) {
            (canvas.metrics.canvasWidthDp - viewportWidthDp).coerceAtLeast(0f).dp.toPx()
        }
        val maxOffsetY = with(density) {
            (contentHeight - viewportHeightDp).coerceAtLeast(0f).dp.toPx()
        }

        var settleJob by remember { mutableStateOf<Job?>(null) }

        suspend fun settleToBounds() {
            val targetX = offsetX.coerceIn(-maxOffsetX, 0f)
            val targetY = offsetY.coerceIn(-maxOffsetY, 0f)
            if (targetX == offsetX && targetY == offsetY) return

            // 起点先快照：动画过程中 offsetX/offsetY 会被不断改写，用它当起点会越弹越偏
            val startX = offsetX
            val startY = offsetY
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            ) { fraction, _ ->
                offsetX = startX + (targetX - startX) * fraction
                offsetY = startY + (targetY - startY) * fraction
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(maxOffsetX, maxOffsetY) {
                    detectDragGestures(
                        onDragStart = {
                            // 用户重新上手时立刻停掉回弹，否则手指和动画会互相抢位置
                            settleJob?.cancel()
                            settleJob = null
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = rubberBand(offsetX + dragAmount.x, maxOffsetX)
                            offsetY = rubberBand(offsetY + dragAmount.y, maxOffsetY)
                        },
                        onDragEnd = {
                            settleJob = scope.launch { settleToBounds() }
                        },
                        onDragCancel = {
                            settleJob = scope.launch { settleToBounds() }
                        },
                    )
                },
        ) {
            // 只有「进入/离开视口」才会让这个值是新的 List，拖动过程中绝大多数帧它是不变的
            val visible: List<Int> by remember(canvas, groupHeights, viewportWidthDp, viewportHeightDp) {
                derivedStateOf {
                    visibleGroupIndices(
                        layout = canvas,
                        groupHeightsDp = groupHeights,
                        viewportWidthDp = viewportWidthDp,
                        viewportHeightDp = viewportHeightDp,
                        offsetXDp = with(density) { offsetX.toDp().value },
                        offsetYDp = with(density) { offsetY.toDp().value },
                        overscanDp = OVERSCAN_DP,
                    )
                }
            }

            CanvasLayer(
                canvas = canvas,
                groupLayouts = groupLayouts,
                groups = groups,
                visible = visible,
                offsetX = offsetX,
                offsetY = offsetY,
                onClick = clickHandler,
            )
        }
    }
}

/**
 * 画布的摆放层：把可见的组按画布坐标 + 偏移放到视口里。
 *
 * 尺寸固定为视口大小，超出部分由外层的 `clipToBounds()` 裁掉。
 * 每组用 `Constraints.fixed(组宽, 组高)` 测量——组的尺寸由几何层决定，
 * 不能让内容反过来决定（否则旋转后的包围盒会和算好的落位对不上）。
 */
@Composable
private fun CanvasLayer(
    canvas: CanvasLayout,
    groupLayouts: List<CollageGroup>,
    groups: List<List<PhotoCard>>,
    visible: List<Int>,
    offsetX: Float,
    offsetY: Float,
    onClick: (Long) -> Unit,
) {
    Layout(
        content = {
            visible.forEach { index ->
                val group = groups[index]
                // key 用组内第一张的 id：一张照片只属于一组，因此唯一
                key(group.first().id) {
                    CollageRow(
                        slots = groupLayouts[index].slots,
                        groupHeightDp = groupLayouts[index].heightDp,
                        cards = group,
                        onClick = onClick,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        layout(constraints.maxWidth, constraints.maxHeight) {
            val groupWidthPx = canvas.metrics.groupWidthDp.dp.roundToPx()

            measurables.forEachIndexed { childIndex, measurable ->
                val index = visible[childIndex]
                val placement = canvas.placements[index]
                val heightPx = groupLayouts[index].heightDp.dp.roundToPx()

                val placeable = measurable.measure(Constraints.fixed(groupWidthPx, heightPx))
                placeable.place(
                    x = placement.xDp.dp.roundToPx() + offsetX.roundToInt(),
                    y = placement.yDp.dp.roundToPx() + offsetY.roundToInt(),
                )
            }
        }
    }
}

/**
 * 一组照片：按几何层给的包围盒落位，卡片自身只负责旋转。
 *
 * 摆放的关键是「包围盒 → 未旋转卡片」的反推：几何层给出的是旋转后包围盒的左上角与宽高，
 * 而 measure 出来的尺寸是未旋转的，所以要把卡片在其包围盒内居中，
 * 旋转后的可见角才落在预定位置上。
 */
@Composable
private fun CollageRow(
    slots: List<PhotoSlot>,
    groupHeightDp: Float,
    cards: List<PhotoCard>,
    onClick: (Long) -> Unit,
) {
    Layout(
        content = {
            // 用下标对应而不是按 id 反查：slots 就是 cards 的前 N 张，顺序严格一致。
            // 反查一旦找不到就会静默跳过一张，导致 measurables 与 slots 索引错位——
            // 那会摆出「照片凭空换位」的诡异结果，比直接空指针更难查。
            slots.forEachIndexed { index, slot ->
                val card = cards[index]
                PhotoCardItem(
                    card = card,
                    onClick = { onClick(card.id) },
                    modifier = Modifier
                        .zIndex(slot.zIndex)
                        .graphicsLayer { rotationZ = slot.rotationDegrees },
                )
            }
        },
    ) { measurables, constraints ->
        val heightPx = groupHeightDp.dp.roundToPx()
        layout(constraints.maxWidth, heightPx) {
            measurables.forEachIndexed { index, measurable ->
                val slot = slots[index]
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

/**
 * 越界阻尼：超出范围的部分只跟 [OVERSCROLL_RESISTANCE] 的比例。
 *
 * 两端都要处理——画布上方/左侧越界是正偏移，下方/右侧是负偏移超过 `-max`。
 */
private fun rubberBand(value: Float, max: Float): Float = when {
    value > 0f -> value * OVERSCROLL_RESISTANCE
    value < -max -> -max + (value + max) * OVERSCROLL_RESISTANCE
    else -> value
}
