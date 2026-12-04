package com.filmto.app.feature.home.component

import androidx.compose.animation.core.FloatExponentialDecaySpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.filmto.app.core.ui.layout.CollagePhoto
import com.filmto.app.core.ui.layout.InfiniteGroupInstance
import com.filmto.app.core.ui.layout.PhotoSlot
import com.filmto.app.core.ui.layout.buildInfiniteWorld
import com.filmto.app.core.ui.layout.computeInfiniteMetrics
import com.filmto.app.core.ui.layout.visibleGroupInstances
import com.filmto.app.domain.model.PhotoCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.floor

/**
 * 预加载边距（dp）。
 *
 * 160 约等于「半个列距」：拖进来的单元已经组合好，不会在划入瞬间才长出来。
 * 原值 240 是凭「三分之二组宽」定的，实测偏保守——一屏十几个单元时它多带几个，
 * 等于多解码 6–8 张真实图片。160 在正常拖动速度下仍有约 150ms 的提前量，
 * 而照片数量直接少了三成。
 */
private const val OVERSCAN_DP = 160f

/**
 * 惯性摩擦系数。1.0 是 Compose 默认，对二维画布明显偏滑——松手能窜出去三四屏。
 * 1.6 大约滑一到两屏停下，正好是「再拖一下就够」的距离。
 */
private const val FLING_FRICTION = 1.6f

/** 低于这个速度（dp/s）就算停了，否则衰减尾巴拖很久，画面像在渗血。 */
private const val FLING_STOP_VELOCITY = 2f

/**
 * 可见集合的量化粒度（dp）。
 *
 * 拖动时偏移每帧都变，但「哪些单元可见」只在跨过单元边界时才变。量化就是把
 * 「每帧重算」压成「每 100dp 重算」，后者在同一份代码里要便宜两个数量级。
 *
 * ## 为什么必须是 100 而不是更大
 *
 * 量化会让可见范围比真实需要**少算最多 100dp**（取的是格子的下界）。
 * 这个缺口必须由 [OVERSCAN_DP] 吃掉，所以它必须小于 160dp。取 100 时还剩 60dp 余量。
 */
private const val VISIBLE_QUANTUM_DP = 100f

/** 向下取整到 [quantum] 的整数倍。0 与负数都要正确落格，所以用 floor 而不是取余。 */
private fun quantize(value: Float, quantum: Float): Float {
    if (!value.isFinite() || quantum <= 0f) return value
    return floor(value / quantum) * quantum
}

/**
 * 无界照片画布（D28）。
 *
 * ## 坐标怎么算
 *
 * 世界偏移是**视口左上角在世界坐标系里的位置**。手指往右拖 10px，
 * 视口就该往左走 10px，所以世界坐标是**减**。屏幕坐标 = 实例世界坐标 − 世界偏移。
 * 没有 clamp，没有回弹——边界是上一版（D27）所有手感问题的共同来源。
 *
 * 横向有统一周期 [computeInfiniteMetrics] 的 `worldWidthDp`，所以 [wrapX] 每帧折回一圈。
 * 折回前后画面逐像素相同，但数值不会无限增长，Float 精度也就不会慢慢烂掉。
 *
 * ## 惯性
 *
 * `detectDragGestures` 不提供速度，所以自己用 [VelocityTracker] 记轨迹，
 * 松手时取两轴速度交给 [animateDecay] 分别衰减。两轴各停各的，
 * 斜着甩会画出弧线而不是沿固定角度直滑——这才有物理感。
 *
 * **按下立即停**：手指一碰画面就取消惯性，否则用户点一下想停下来，
 * 结果点进了详情页，返回时画面还在飘。
 *
 * ## 拖动流畅度的三处要害（D31 / D33，都改回去必卡）
 *
 * 1. **偏移只能在 measure 域读**：以 [FloatState] 传入 [CanvasLayer]，
 *    在 measure 块内读值。在组合阶段读会让手指每移动一像素就重组整棵画布。
 * 2. **量化必须分层**：量化值本身要是一个独立的派生状态。
 *    把 `quantize()` 写在 `visibleGroupInstances` 的 lambda 内部等于没量化——
 *    每帧仍要把整个函数跑完，才知道结果没变。
 * 3. **可见实例必须有稳定 key**：否则跨格时 Compose 按索引错位复用节点，
 *    20 张卡同时换 `card` 参数，`AsyncImage` 逐个重新解析 model。
 *
 * @param state 世界种子与视口偏移。由宿主用 [rememberWorldCanvasState] 持有，
 *   这样从详情页返回、切换排布模式都不会丢位置。
 * @param onInteractionChange 拖动或惯性进行中回报 `true`。宿主据此降低 Dock 的
 *   模糊强度——画布在动时 `hazeSource` 每帧重绘，30dp 模糊的每帧重算会明显抢 GPU。
 */
@Composable
fun InfinitePhotoCanvas(
    cards: List<PhotoCard>,
    state: WorldCanvasState,
    onPhotoClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onInteractionChange: (Boolean) -> Unit = {},
) {
    // 用 rememberUpdatedState 把回调固化成稳定引用：宿主每次重组都会传新 lambda，
    // 不固化的话所有卡片的跳过优化全部失效
    val latestOnPhotoClick = rememberUpdatedState(onPhotoClick)
    val clickHandler: (Long) -> Unit = remember { { id -> latestOnPhotoClick.value(id) } }
    val latestOnInteraction = rememberUpdatedState(onInteractionChange)
    val interactionHandler: (Boolean) -> Unit =
        remember { { active -> latestOnInteraction.value(active) } }

    val collages = remember(cards) {
        cards.map { CollagePhoto(photoId = it.id, rawAspectRatio = it.rawAspectRatio) }
    }
    val photoById = remember(cards) { cards.associateBy { it.id } }

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()

        // BoxWithConstraintsScope 的接收者在 derivedStateOf / remember 的 lambda 里会丢失，
        // 先取局部值；这两个只在约束变化时变，捕获安全
        val viewportWidthDp = maxWidth.value
        val viewportHeightDp = maxHeight.value

        val metrics = remember(viewportWidthDp) { computeInfiniteMetrics(viewportWidthDp) }
        val world = remember(collages, metrics, state.seed) {
            buildInfiniteWorld(photos = collages, metrics = metrics, seed = state.seed)
        }

        // 状态来自宿主的 WorldCanvasState（D33）：用 State 对象而不是 `by` 委托，
        // 惯性协程要在多个 launch 里写同一个值，直接持有 state 比持有属性委托清楚
        val worldX = state.offsetX
        val worldY = state.offsetY

        val worldWidthDp = metrics.worldWidthDp
        var flingJob by remember { mutableStateOf<Job?>(null) }
        val velocityTracker = remember { VelocityTracker() }
        // 用 Float 版衰减规格：二维画布要两个轴各跑一条衰减曲线。
        // 泛型 `DecayAnimationSpec<Float>` 只能交给 Animatable，而 Animatable 会引入
        // 第二份位置状态（和 worldX/worldY 打架），所以走 Float 低层 API
        val decay = remember {
            FloatExponentialDecaySpec(
                frictionMultiplier = FLING_FRICTION,
                absVelocityThreshold = FLING_STOP_VELOCITY,
            )
        }

        // 第一层派生：偏移按格量化。这一层每帧都会重算，但它只是一次除法和取整。
        // 关键是**结果没变就不会把失效传给下游**——这才是量化起作用的地方。
        // 上一版把 quantize 写进第二层的 lambda 内部，等于每帧都要跑完整个可见性计算，
        // 量化形同虚设（D33 修）。
        // 以 worldX/worldY 为 remember key：状态对象换了（恢复存档）就得重新捕获引用，
        // 否则派生状态读的还是旧那一个
        val quantizedX by remember(worldX) {
            derivedStateOf { quantize(worldX.floatValue, VISIBLE_QUANTUM_DP) }
        }
        val quantizedY by remember(worldY) {
            derivedStateOf { quantize(worldY.floatValue, VISIBLE_QUANTUM_DP) }
        }

        // 第二层派生：可见集合。只依赖量化后的值，所以拖动 100dp 以内根本不会进这里
        val visible: List<InfiniteGroupInstance> by remember(world, viewportWidthDp, viewportHeightDp) {
            derivedStateOf {
                visibleGroupInstances(
                    world = world,
                    viewportWidthDp = viewportWidthDp,
                    viewportHeightDp = viewportHeightDp,
                    // 量化只影响「选中哪些单元」，不影响落点——实例的 xDp/yDp 始终是世界精确坐标
                    worldXDp = quantizedX,
                    worldYDp = quantizedY,
                    overscanDp = OVERSCAN_DP,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                // 外层只做一件事：手指落下就掐掉惯性。不消费事件，内层拖动手势照常收到事件
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        flingJob?.cancel()
                        flingJob = null
                    }
                }
                .pointerInput(worldWidthDp) {
                    detectDragGestures(
                        onDragStart = {
                            flingJob?.cancel()
                            flingJob = null
                            velocityTracker.resetTracking()
                            // 先报 true、再启动：上一轮 fling 被 cancel 时不会执行到它自己的
                            // 「报 false」那行（挂起点抛 CancellationException，后续语句跳过），
                            // 所以不需要额外的竞态保护
                            interactionHandler(true)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            // 手指位移是 px、世界坐标是 dp：除一次 density，不取整，不累积误差
                            worldX.floatValue = wrapX(
                                worldX.floatValue - dragAmount.x / density.density,
                                worldWidthDp,
                            )
                            worldY.floatValue -= dragAmount.y / density.density
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity()
                            val vxDp = velocity.x / density.density
                            val vyDp = velocity.y / density.density
                            if (vxDp == 0f && vyDp == 0f) {
                                interactionHandler(false)
                                return@detectDragGestures
                            }

                            val startX = worldX.floatValue
                            val startY = worldY.floatValue
                            flingJob = scope.launch {
                                // 两轴各跑各的衰减，任一轴停下不影响另一轴：
                                // 斜着甩出去会走出一条弧线，而不是沿固定角度直滑
                                coroutineScope {
                                    launch {
                                        animateDecay(startX, -vxDp, decay) { value, _ ->
                                            worldX.floatValue = wrapX(value, worldWidthDp)
                                        }
                                    }
                                    launch {
                                        animateDecay(startY, -vyDp, decay) { value, _ ->
                                            worldY.floatValue = value
                                        }
                                    }
                                }
                                // 只有两轴都自然衰减完才会走到这里。被新触摸取消时
                                // 挂起点直接抛异常，这一行不会执行——正是我们要的：
                                // 新的拖动已经在 onDragStart 里重新报了 true
                                interactionHandler(false)
                            }
                        },
                        // 手势被上层抢走时不要留下没人管的 fling
                        onDragCancel = {
                            flingJob?.cancel()
                            flingJob = null
                            interactionHandler(false)
                        },
                    )
                },
        ) {
            CanvasLayer(
                cardWidthDp = metrics.cardWidthDp,
                visible = visible,
                // 传 State 对象本身，不在这里读 `.floatValue`：
                // 在组合阶段读值会让整个画布每帧重组（见 CanvasLayer 的注释）。
                // State 是稳定引用，传它不会让 CanvasLayer 因为偏移变化而重组。
                worldX = worldX,
                worldY = worldY,
                photoById = photoById,
                onClick = clickHandler,
            )
        }
    }
}

/**
 * 画布摆放层：把可见实例按「世界坐标 − 世界偏移」放到屏幕上。
 *
 * ## 为什么偏移量是 `FloatState` 而不是 `Float`（性能关键）
 *
 * 这是整块画布唯一的性能命门，改回去必卡。
 *
 * 偏移量如果作为普通参数传进来，就必须在**组合阶段**读值。于是手指每移动一像素，
 * 一次组合就会作废：`CanvasLayer` 及它下面十几个单元、十几张卡片全部重组，每张卡片里的
 * `stringResource` 查找、`DateTimeFormatter`、`AsyncImage` 的 model 解析、
 * `Brush` 与 modifier 链全部重建。紧接着 `Layout` 的 measure 块重跑。
 * 一次拖动 60 帧就是 60 次全量重组——这就是「掉帧」的直接原因。
 *
 * 传 `FloatState` 之后，读值的动作发生在 **measure 块内**。Compose 的 snapshot 观察是
 * 按域分离的：在 measure 里读 state 只会把这个读取登记到**布局观察域**，
 * 值变化时调用 `invalidateMeasurement()`——只重跑 measure，**一次组合都不发生**。
 *
 * 而 measure 本身也几乎免费：子节点的 constraints 没变，`LayoutNode.remeasure()`
 * 会直接复用上次的 `MeasureResult`，不重新执行子节点的 measurePolicy。
 * 真正执行的只有 `place()`，也就是给每个节点写一个整数偏移。
 * 这也是 `LazyList` 滚动时走的同一条路径。
 *
 * ## 为什么 content 里要 `key(instanceKey)`（D33）
 *
 * `visible` 的顺序是「横周期 → 列 → 竖周期 → 行」。视口一移动，最前面的几个单元
 * 离开视口、后面的整体前移。不加 key 时 Compose 按**索引**匹配，第 i 个节点拿到的
 * 就换成了别人，于是所有卡片的 `card` 参数同时变化、`AsyncImage` 逐个重新解析 model。
 * 加 key 之后只有「真正进出视口的那几个」被创建/销毁，中间的只是被移动。
 *
 * ## 尺寸固定为视口
 *
 * 超出部分由外层 `clipToBounds()` 裁掉——这也是为什么可以放心让实例坐标是负的：
 * 画不到的会被裁，不拖累布局。
 */
@Composable
private fun CanvasLayer(
    cardWidthDp: Float,
    visible: List<InfiniteGroupInstance>,
    worldX: FloatState,
    worldY: FloatState,
    photoById: Map<Long, PhotoCard>,
    onClick: (Long) -> Unit,
) {
    Layout(
        content = {
            visible.forEach { instance ->
                // key 必须取稳定身份，不能取 instance 对象本身：实例每次重算都是新对象
                key(instance.instanceKey) {
                    CollageGroupLayer(
                        instance = instance,
                        photoById = photoById,
                        onClick = onClick,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        layout(constraints.maxWidth, constraints.maxHeight) {
            // 单元宽由几何层决定，不能让内容反过来决定尺寸：
            // 否则旋转后的包围盒会和算好的落位对不上，相邻照片开始互相压
            val cardWidthPx = cardWidthDp.dp.roundToPx()
            // 偏移在 measure 域里读：只登记布局依赖，不触发组合
            val offsetXPx = worldX.floatValue.dp.roundToPx()
            val offsetYPx = worldY.floatValue.dp.roundToPx()

            measurables.forEachIndexed { index, measurable ->
                val instance = visible[index]
                val heightPx = instance.group.collage.heightDp.dp.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(cardWidthPx, heightPx))
                placeable.place(
                    x = instance.xDp.dp.roundToPx() - offsetXPx,
                    y = instance.yDp.dp.roundToPx() - offsetYPx,
                )
            }
        }
    }
}

/**
 * 一个单元（D32 起恒为 1 张照片）：按几何层给的包围盒落位，卡片自身只负责旋转。
 *
 * 摆放的关键是「包围盒 → 未旋转卡片」的反推：几何层给出的是旋转后包围盒的左上角与宽高，
 * 而 measure 出来的尺寸是未旋转的，所以要把卡片在其包围盒内居中，
 * 旋转后的可见角才落在预定位置上。
 */
@Composable
private fun CollageGroupLayer(
    instance: InfiniteGroupInstance,
    photoById: Map<Long, PhotoCard>,
    onClick: (Long) -> Unit,
) {
    val slots = instance.group.collage.slots

    // 先把「槽位 → 卡片」解析成对，再拿它同时驱动组合与测量。
    // 若在组合里判空、测量里按下标取，一处缺失就会让 measurables 与 slots 错位，
    // 摆出「照片凭空换位」的结果，比直接崩掉更难查
    val resolved: List<Pair<PhotoSlot, PhotoCard>> = remember(slots, photoById) {
        slots.mapNotNull { slot -> photoById[slot.photoId]?.let { slot to it } }
    }

    Layout(
        content = {
            resolved.forEach { (slot, card) ->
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
        val heightPx = instance.group.collage.heightDp.dp.roundToPx()
        layout(constraints.maxWidth, heightPx) {
            measurables.forEachIndexed { index, measurable ->
                val slot = resolved[index].first
                val cardWidthPx = slot.widthDp.dp.roundToPx()
                val cardHeightPx = slot.heightDp.dp.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(cardWidthPx, cardHeightPx))
                placeable.place(
                    x = slot.xDp.dp.roundToPx() +
                        (slot.rotatedWidthDp.dp.roundToPx() - cardWidthPx) / 2,
                    y = slot.yDp.dp.roundToPx() +
                        (slot.rotatedHeightDp.dp.roundToPx() - cardHeightPx) / 2,
                )
            }
        }
    }
}

/**
 * 把世界坐标折回一圈内。
 *
 * 折回前后画面**逐像素相同**（世界在横向上是周期性的），所以不影响观感，
 * 只是防止数值无限增长。Float 在 1e7 量级的精度是 1px，无界拖动迟早会到那里，
 * 那时画面会出现「拖到某处突然抖一下」。
 */
private fun wrapX(value: Float, width: Float): Float {
    if (!width.isFinite() || width <= 0f) return value
    val wrapped = value % width
    return if (wrapped < 0f) wrapped + width else wrapped
}
