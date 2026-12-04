package com.filmto.app.core.ui.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.glass.rememberDockGlassStyle
import com.filmto.app.core.ui.glass.rememberSelectionGlassStyle
import com.filmto.app.core.ui.navigation.AppTab
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.core.ui.theme.GlassEdgeFade
import com.filmto.app.core.ui.theme.GlassEdgeHighlight
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.hazeGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Dock 高度，同时被一级页面的内容区底部留白引用，避免两处写不同数值导致遮挡。 */
val DockHeight = 64.dp

/** Dock 距底部安全区的间距（DESIGN_BASELINE §6）。 */
val DockMargin = 12.dp

/**
 * Dock 实际占掉的竖向空间 = 本体 + 底部间距 + 系统导航区。
 *
 * **这是唯一一处算法**（D43）：一级页面的列表底部留白、首页 FAB 的上浮距离、
 * Snackbar 的让位都读它。以前这三个值各自在自己页面里算，多一个页面就多抄一遍，
 * 抄错的表现是「最后一张卡片被 Dock 压住一半」，而且在 360dp 屏上看不出来。
 */
@Composable
fun rememberDockOccupiedHeight(): Dp = DockHeight + DockMargin +
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** Dock 内容距左右边缘。同时是选中胶囊的基准左边界，两处必须一致。 */
private val DockPadding = 6.dp

/**
 * 选中胶囊高度。
 *
 * 取 `DockHeight - 2 × 6dp = 52dp`：上下各留 6dp，与左右的 [DockPadding] 同为 6dp 节奏。
 * 不留更多是因为胶囊再矮就包不住「24dp 图标 + 3dp + 12sp 文字」这一列内容（实测约 43dp），
 * 会变成「图标露在胶囊外面」，读起来像错位而不是选中。
 */
private val CapsuleHeight = 52.dp

/**
 * 胶囊左右各内缩的量。
 *
 * 格宽 = (Dock 宽 − 2×6dp) / 3，在 360dp 屏上约 116dp。胶囊宽 = 116 − 2×4 = 108dp，
 * 两侧各留 4dp 呼吸。**不能再宽**：相邻格之间会连成一条溜出格子的长条，
 * 拖动时看起来像「一根滑轨」而不是「一个跟着手指的胶囊」。
 */
private val CapsuleInset = 4.dp

/**
 * 胶囊的三档缩放（D34，仿 iOS 26 的 liquid glass 反馈）。
 *
 * | 状态 | 缩放 | 意图 |
 * | --- | --- | --- |
 * | 静止 | 1.00 | — |
 * | 按下 | 1.04 | 告诉手指「按到了」，幅度必须小于 Material 的 ripple 扩散感 |
 * | 长按 | 1.08 | 长按 400ms 后进入「可拖动」的提示 |
 * | 拖动 | 1.10 | 跟上手指时的最大态 |
 *
 * 上限 1.10 是**空间约束**：胶囊宽 108dp，放大 10% 后为 118.8dp，而格宽 116dp ——
 * 已经略微越过本格边界。再大就会压到相邻格，静止时看起来像没对齐。
 */
private const val CapsuleScalePressed = 1.04f
private const val CapsuleScaleLongPress = 1.08f
private const val CapsuleScaleDragging = 1.10f

/** 长按判定阈值。与平台 `ViewConfiguration.getLongPressTimeout()` 默认值一致。 */
private const val LongPressTimeoutMs = 400L

/**
 * 胶囊吸附与切换用的弹簧。
 *
 * 用 `DampingRatioNoBouncy` 而不是默认的 0.75：胶囊是一个「位置指示器」，
 * 带过冲会让人以为它要越过目标格再弹回来。`StiffnessMediumLow` 与项目内
 * 其他回弹动画（如画布橡皮筋）保持同一档刚度。
 */
private val CapsuleSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/** Dock 的三个入口（D17）。 */
private data class DockEntry(
    val tab: AppTab,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val labelRes: Int,
)

private val dockEntries = listOf(
    DockEntry(AppTab.HOME, R.drawable.ic_tab_home, R.string.home_tab_home),
    DockEntry(AppTab.FILM, R.drawable.ic_tab_film, R.string.home_tab_film),
    DockEntry(AppTab.MORE, R.drawable.ic_tab_more, R.string.home_tab_more),
)

/**
 * 悬浮 Dock（DESIGN_BASELINE §6，D34 改为折射玻璃 + 可拖动胶囊）。
 *
 * ## 它属于整个应用，不属于某一个页面（D43）
 *
 * 由 `FilmtoApp` 的 shell 统一渲染：一级目的地（首页 / 胶卷库）共用同一个实例，
 * 切 tab 时胶囊从旧格滑到新格，Dock 本体不重建——玻璃不会闪一下白。
 *
 * **任何页面都不许自己再摆一条 Dock**。以前 FilmtoDock 在 `HomeScreen` 的 Box 里，
 * 胶卷页要显示它只有两条路：把 `HomeScreen` 的整棵内容树搬过去（等于复制首页），
 * 或者照着写一条"看起来一样"的（那必然会不一样：白霜、投影、胶囊弹簧、拖动）。
 * 两条都会被用户一眼看穿。
 *
 * ## 两层材质
 *
 * | 层 | 材质 | 采样 | 作用 |
 * | --- | --- | --- | --- |
 * | 底 | `GlassStyle.regular` | `HazeInput.Backdrop(glassBackdrop)` | 整条 Dock 的「厚度」 |
 * | 选中指示器 | `GlassStyle.clear` | 同一个 backdrop | 比底更透的一小块，指认当前入口 |
 *
 * 两者**采样同一个源**（照片层），不是「胶囊采样 Dock」。这是刻意的：clear 的语义就是
 * 「更清楚地看到背后的东西」，如果胶囊采样的是已经白霜化 86% 的 Dock 结果，
 * 它只会是一块更白的小方块，反而不如底层透。
 *
 * 所以 `glassBackdrop` 必须是**当前一级页面内容层**注册的那个 `HazeState`
 * （shell 持有并下发）。给它一个没人 `hazeSource` 过的 state，玻璃会退化成白板。
 *
 * ## 胶囊怎么移动
 *
 * 位置由一个**浮点索引** `index` 驱动，不在组合阶段算像素：
 *
 * - 切 tab：`Animatable.animateTo(目标索引)`，弹簧过渡
 * - 拖动中：另用一个 `dragIndex` 覆盖（不写进 `Animatable`，避免每帧抢 mutex）
 * - 最终位移在 `graphicsLayer` 的 lambda 里读 → **draw 阶段取 state，零重组零重排**
 *
 * 这条约束和 D31 是同一个教训：把逐帧变化的值读进组合阶段，等于每帧重建整棵子树。
 * 这里如果把胶囊位置算成 `Modifier.offset` 的参数，拖动时每帧会触发一次 relayout。
 *
 * ## 手势为什么自己接管
 *
 * `selectable` 会在 down 时就消费事件，父节点拿不到后续移动，拖动就做不出来。
 * 所以整条 Dock 由一个 `pointerInput` 统一处理「按下 / 拖动 / 抬起」，三个入口改用
 * `semantics { role = Tab; selected; onClick }` 保留无障碍能力——TalkBack 双击仍能激活。
 * 代价是失去 Material 的 ripple，这与 iOS 风格本来就没有 ripple 是一致的。
 *
 * ## 降级
 *
 * - `glassBackdrop == null`（@Preview、无滚动内容的页面）：退回实心 `surface` + 描边。
 * - Android 11 及以下：Haze 不平滑，走样式里的 `fallbackColor`（98% 白），
 *   视觉上接近实心。此时**没有手绘描边**——glass 分支的描边来自 rim highlight，
 *   降级态不画 rim，只靠 fallback 填充与投影区分。
 */
@Composable
fun FilmtoDock(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    glassBackdrop: HazeState? = null,
    interacting: State<Boolean>? = null,
) {
    val entries = dockEntries
    val selectedIndex = entries.indexOfFirst { it.tab == selected }.coerceAtLeast(0)

    // 手势层在 `pointerInput` 的 block 里判断「这一下是不是要点到自己」，
    // 而那个 block 只在 key（格宽 / 格数）变化时重启。直接在 block 里读 [selected]
    // 会把它**冻结在首次组合那一刻**：从首页点「胶卷」能过去（`FILM != HOME` 成立），
    // 到了胶卷库再点「首页」就不动了（`HOME != HOME` 不成立）——这正是 D43 后的实测症状。
    // 用 rememberUpdatedState 兜住：block 里读的是 state 的当前值，不是捕获的快照。
    // [onSelect] 同理：它是 shell 每次重组新建的 lambda，虽然闭包读到的 route 是稳定的
    // delegate、行为上不会错，但一并走 updated state 才不会在下次改签名时又踩一遍。
    val currentSelected = rememberUpdatedState(selected)
    val currentOnSelect = rememberUpdatedState(onSelect)

    val dockStyle = rememberDockGlassStyle(compact = interacting?.value == true)
    val selectionStyle = rememberSelectionGlassStyle()
    val shape = RoundedCornerShape(percent = 50)

    // 胶囊的静止索引。选中项变化时它负责「滑过去」。
    val restingIndex = remember { Animatable(selectedIndex.toFloat()) }
    // 拖动中的索引。null = 不在拖动，此时位置回落到 restingIndex。
    // 单独一个 state 而不是继续用 Animatable：拖动每帧都要改位置，
    // 若与吸附动画共用同一个 Animatable，会不断互相 cancel。
    val dragIndex = remember { mutableStateOf<Float?>(null) }
    val pressed = remember { mutableStateOf(false) }
    val dragging = remember { mutableStateOf(false) }
    val longPressed = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 外部切换选中（点击、或首页把 selected 固定成 HOME）时让胶囊归位
    LaunchedEffect(selectedIndex) {
        if (dragIndex.value == null && restingIndex.value != selectedIndex.toFloat()) {
            restingIndex.animateTo(selectedIndex.toFloat(), CapsuleSpring)
        }
    }

    // 长按放大：400ms 后进入提示态。手指一抬立刻复位，
    // 不能等拖动状态一起清，否则「按下→长按→松开」会残留放大
    LaunchedEffect(pressed.value) {
        if (pressed.value) {
            delay(LongPressTimeoutMs)
            longPressed.value = true
        } else {
            longPressed.value = false
        }
    }

    val scaleTarget = when {
        dragging.value -> CapsuleScaleDragging
        longPressed.value -> CapsuleScaleLongPress
        pressed.value -> CapsuleScalePressed
        else -> 1f
    }
    // 只在 graphicsLayer 里读它，所以动画每帧不会导致重组
    val capsuleScale = animateFloatAsState(
        targetValue = scaleTarget,
        animationSpec = CapsuleSpring,
        label = "capsule-scale",
    )

    // 有采样源才上玻璃；否则退回实心。两者都不需要调用方再额外画背景。
    val dockSurface = if (glassBackdrop != null) {
        Modifier.hazeGlass(
            input = HazeInput.Backdrop(glassBackdrop),
            style = dockStyle,
            // Balanced：Dock 是常驻元素，用 Quality 换不来可感知的画质提升，
            // 却要在整屏照片持续重绘时一直付采样成本
            performanceMode = HazePerformanceMode.Balanced,
        )
    } else {
        Modifier
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(GlassEdgeHighlight, GlassEdgeFade),
                ),
                shape = shape,
            )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(DockHeight)
            // 投影用 ambient + spot 两层淡色：默认纯黑的 12dp 阴影会在白地板上压出一圈灰，
            // 看起来像「贴了一张白卡」，而不是「浮在最上面的一层玻璃」（D24）
            .shadow(
                elevation = 12.dp,
                shape = shape,
                clip = false,
                ambientColor = CardShadowAmbient,
                spotColor = CardShadowSpot,
            )
            .then(dockSurface)
            .selectableGroup(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val tabCount = entries.size
        val tabWidthDp = (maxWidth - DockPadding * 2) / tabCount

        // 像素换算在组合里算一次即可：这些值只在尺寸变化时变，
        // 拖动过程中读的是它们，不是重算它们
        val tabWidthPx = with(density) { tabWidthDp.toPx() }
        val paddingPx = with(density) { DockPadding.toPx() }
        val capsuleInsetPx = with(density) { CapsuleInset.toPx() }

        /**
         * 把手指的 x 折算成浮点索引。
         *
         * 偏移半格（`- 0.5f`）是因为索引表示的是**胶囊中心**落在第几个格子的中心：
         * 手指在格正中时索引应为整数。夹取到 `[0, tabCount-1]` 让胶囊在两个端格
         * 内就停住，不会滑出 Dock 的圆角。
         *
         * 两次 `coerceAtLeast` 不是防御性冗余：首帧 `maxWidth` 可能为 0
         * （父级尚未测量完），此时 `coerceIn(0f, 0f - 0.001f)` 的区间是**反的**，
         * `Float.coerceIn` 会直接抛 `IllegalArgumentException`。
         */
        fun indexAt(x: Float): Float {
            val stridePx = tabWidthPx.coerceAtLeast(1f)
            val usableWidthPx = stridePx * tabCount
            val relative = (x - paddingPx).coerceIn(0f, usableWidthPx - 0.001f)
            return (relative / stridePx - 0.5f).coerceIn(0f, (tabCount - 1).toFloat())
        }

        // 选中胶囊。先在 DockPadding 处放好「第 0 格」的姿态，
        // 之后所有位移都由 translationX 表达——它属于绘制阶段，不参与布局
        Box(
            modifier = Modifier
                .padding(start = DockPadding)
                // 极窄宽度下格宽可能小于 2×CapsuleInset（负数宽会崩），夹一下
                .width((tabWidthDp - CapsuleInset * 2).coerceAtLeast(0.dp))
                .height(CapsuleHeight)
                .graphicsLayer {
                    // draw 阶段读 state：拖动时只重绘胶囊，不重组、不重排整条 Dock
                    val index = dragIndex.value ?: restingIndex.value
                    translationX = tabWidthPx * index + capsuleInsetPx
                    val scale = capsuleScale.value
                    scaleX = scale
                    scaleY = scale
                }
                .then(
                    if (glassBackdrop != null) {
                        Modifier.hazeGlass(
                            input = HazeInput.Backdrop(glassBackdrop),
                            style = selectionStyle,
                            // 胶囊只有 108×52dp，Performance 档的采样精度损失在这个
                            // 尺寸上基本不可见，但它能把第二层玻璃的成本压下来
                            performanceMode = HazePerformanceMode.Performance,
                        )
                    } else {
                        Modifier.background(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(percent = 50),
                        )
                    },
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = DockPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entries.forEachIndexed { index, entry ->
                DockTab(
                    entry = entry,
                    selected = entry.tab == selected,
                    // 拖动期间胶囊会经过未选中项：clear 胶囊的白霜只有 0.62，
                    // 未选中的 onSurfaceVariant 在它上面只有 3.4:1，不达标。
                    // 所以这个期间所有入口统一提到 onSurface（6.47:1）
                    liftContrast = dragging.value,
                    onClick = {
                        // 与手势层读同一个来源，避免 TalkBack 与手指走两套判定
                        if (entry.tab != currentSelected.value) currentOnSelect.value(entry.tab)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 手势层放在内容之上：自己接管按下/拖动/抬起，
        // 子节点的 semantics onClick 仍然保留给 TalkBack
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(tabWidthPx, tabCount) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        pressed.value = true
                        val pressedIndex = indexAt(down.position.x)
                        var movedIndex = pressedIndex
                        var isDragging = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            if (!isDragging &&
                                abs(change.position.x - down.position.x) >
                                viewConfiguration.touchSlop
                            ) {
                                isDragging = true
                                dragging.value = true
                                // 越过 slop 的瞬间就把长按提示清掉：
                                // 拖动本身已经放得更大了，两个状态叠加会读到 1.08 而不是 1.10
                                longPressed.value = false
                            }
                            if (isDragging) {
                                movedIndex = indexAt(change.position.x)
                                dragIndex.value = movedIndex
                                change.consume()
                            }
                        }

                        pressed.value = false
                        dragging.value = false
                        dragIndex.value = null

                        val target = (if (isDragging) movedIndex else pressedIndex)
                            .roundToInt()
                            .coerceIn(0, tabCount - 1)

                        // 先让位置回到静止索引再动画过去：dragIndex 清空的瞬间位置会
                        // 跳回 restingIndex 的旧值，若不同时启动动画就会看到一次闪跳
                        scope.launch { restingIndex.animateTo(target.toFloat(), CapsuleSpring) }
                        // 读 currentSelected.value 而不是 selected：见上面 currentSelected 的注释，
                        // 这个 block 不会因选中项变化而重启
                        if (entries[target].tab != currentSelected.value) {
                            currentOnSelect.value(entries[target].tab)
                        }
                    }
                },
        )
    }
}

/**
 * 一个入口。
 *
 * 不用 `selectable`：它会在 down 时就消费事件，导致父级的拖动拿不到后续移动。
 * 这里改用 `semantics` 挂 `role` / `selected` / `onClick`，TalkBack 双击激活的行为不变。
 */
@Composable
private fun DockTab(
    entry: DockEntry,
    selected: Boolean,
    liftContrast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 选中用主文字色，未选中用次级文字色。
    //
    // 这里不用 §6 原写的 InkTertiary(#9A9A9A)：它在白底上只有 2.8:1，
    // 12sp 的导航文字低于 4.5:1 就属于不可读级别。
    // InkSecondary 在 Dock 的 0.86 白霜上是 4.79:1，达标。
    //
    // liftContrast：拖动期间胶囊会滑过未选中项，而胶囊的白霜只有 0.62，
    // 此时 onSurfaceVariant 掉到 3.4:1。所以这个期间统一提到 onSurface。
    val contentColor = if (selected || liftContrast) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val label = stringResource(entry.labelRes)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .semantics {
                this.selected = selected
                role = Role.Tab
                onClick(label = label) {
                    onClick()
                    true
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = entry.iconRes),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = contentColor,
        )
        Text(
            modifier = Modifier.padding(top = 3.dp),
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = contentColor,
        )
    }
}
