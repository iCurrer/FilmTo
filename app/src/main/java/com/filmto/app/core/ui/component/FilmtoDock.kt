package com.filmto.app.core.ui.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import com.filmto.app.core.ui.glass.rememberSelectionGlassStyle
import com.filmto.app.core.ui.navigation.AppTab
import com.filmto.app.core.ui.theme.DockFloatShadow
import com.filmto.app.core.ui.theme.DockFloatShadowAmbient
import com.filmto.app.core.ui.theme.DockFrostBase
import com.filmto.app.core.ui.theme.DockHalo
import com.filmto.app.core.ui.theme.DockFrostHighlight
import com.filmto.app.core.ui.theme.DockFrostInnerShade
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
 * ## 两层材质（D52 改：大胶囊去玻璃，改雾面）
 *
 * | 层 | 材质 | 是否采样背景 | 作用 |
 * | --- | --- | --- | --- |
 * | 底（大胶囊） | **雾面**：竖向白→浅灰渐变 + 上下内阴影 + 16dp 外投影 | **否** | 一整块有厚度的板 |
 * | 选中指示器（小胶囊） | `GlassStyle.clear` | 是 | 比底更透的一小块，指认当前入口 |
 *
 * **大胶囊为什么不用玻璃**：折射与镜面反光在 64dp 高的长条上会被拉成一道横向亮带，
 * 压在照片墙上像「一块脏掉的塑料」；而真正需要厚的只有选中那一块。
 * 雾面不采样背景，于是它在任何页面（包括纯白空态）上都长得一样，
 * 也不会因为背后是暗照片而发灰——旧实现在纯黑照片上白霜会显脏。
 *
 * **「阴阳」是这一版的全部手法**，一共三笔，缺一笔就退回「贴纸」：
 *
 * 1. **阳**：竖向渐变顶部纯白 `DockFrostHighlight`，0.55 处过渡到 `DockFrostBase`；
 * 2. **阴（内）**：顶边 12dp、底边 18dp 两条向内衰减的极淡暗边。**它们不是边框**——
 *    边框是一条看得见的线，内阴影只让人感觉「边缘略暗」。底边比顶边宽，因为「下半部背光」
 *    是厚度感的主要来源；顶边那一笔的作用是**把白高光框在 Dock 内部**，否则亮的部分会溢出去；
 * 3. **阴（外）**：16dp 外投影，专门一档色值。它画在 Dock **外面**，说明「浮在页面之上」；
 *    内阴影画在**里面**，说明「自己也是块实体」。两者叠加才不是「贴了一张纸」（D24 的老问题）。
 *
 * **不加边框**（主人明确要求）：`border` 画实线，哪怕 1dp 也会被看出来；本实现一条都没有。
 *
 * ## `glassBackdrop` 现在只服务小胶囊
 *
 * 小胶囊（clear）**采样照片层**而不是 Dock 自身：clear 的语义是「更清楚地看到背后的东西」，
 * 若采样已经白霜化的 Dock 结果，它只会是一块更白的小方块。
 *
 * 所以 `glassBackdrop` 必须是**当前一级页面内容层**注册的那个 `HazeState`（shell 持有并下发）。
 * 给它一个没人 `hazeSource` 过的 state，小胶囊会退化成白块。
 *
 * 大胶囊不再依赖它：传 `null`（@Preview）时整条 Dock 依然完整——这是 D52 的附带收益，
 * 以前 Dock 在预览里是「白底 + 描边」的降级形态，现在就是最终形态。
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
 * - 大胶囊（雾面）**没有降级态**：它不采样背景，所有版本表现一致。
 * - 小胶囊：`glassBackdrop == null` 时退回 90% 白实心胶囊；Android 11 及以下 Haze 不平滑，
 *   走样式里的 `fallbackColor`（98% 白），视觉上接近实心。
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

    // 大胶囊（Dock 本体）不再用玻璃（D52），所以这里不再构造 dockStyle。
    // 只有选中胶囊还留着 glass——它是"小胶囊"，也是唯一需要"比底更透"的那一小块。
    // 大胶囊已是雾面（D52），`interacting` 对它不再有作用——只有小胶囊的 glass
    // 还需要知道"页面在动"（`FilmtoDock` 的调用方仍会传，别删参数：
    // 删了会让 FilmtoApp 的两个调用点一起改，而将来小胶囊若换成 blur 又要加回来）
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

    // 大胶囊（Dock 本体）改成**雾面**（D52）：不用 Haze、不加任何描边。
    //
    // 为什么不再用 glass：主人的判断是"整条 Dock 的折射玻璃在照片墙上像一块脏掉的塑料"
    // ——折射与镜面反光在 64dp 高的长条上会被拉成一道横向亮带，而真正需要「厚」的
    // 只有选中的小胶囊。雾面只靠色阶与明暗，不需要采样源，于是这一层在任何页面
    // （含纯白空态）上都长得一样，也不会因为背后是暗照片而发灰。
    val dockSurface = Modifier.background(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                // 阳：顶部 `#F7F7F7` → 0.45 处落到 `#F0F0F0`。
                // 高光只敢给到 #F7F7F7（不是纯白）：纯白高光比底色还亮，
                // 与下面的暗边互相衬托，就是"顶部一道黑边"的成因之一（D52·2）
                0f to DockFrostHighlight,
                0.45f to DockFrostBase,
                1f to DockFrostBase,
            ),
        ),
        shape = shape,
    )

    // 外圈光晕（阴阳的"阴"）：一个比 Dock 大 2×HaloSpread 的 Box，
    // 用"中心透明 → 边缘 8% 黑"的径向渐变，让 Dock 四周有一圈极淡的暗。
    //
    // 这是"和白色背景融为一体"的正解：Dock 底色已经被对比度卡死在 #F0F0F0
    // （再深未选中文字就掉到 4.5:1 以下），剩下的分离只能靠**外圈**做，
    // 而不是继续压暗本体、也不是加描边。
    //
    // 画在 Dock 的 `shadow` 之前、同一个 Box 里：它在布局上不占位（
    // `matchParentSize` 之外用负 padding 会改变测量），所以这里用
    // `Modifier.offset` + 固定尺寸在 draw 阶段外扩——见 `DockHaloBackdrop`。
    // **不能**把 `modifier`（含 fillMaxWidth）交给这个外层 Box：
    // 那样它的高度会被内容撑开，而 `DockHaloBackdrop` 的 `fillMaxSize` 就铺满了
    // 一整块矩形——实测表现是"Dock 上方 24dp 全是 237 的灰"（页面本该是 250）。
    // 光晕层必须和 Dock 本体**同尺寸**，靠 `NegativeOffset` 画到边界外面。
    Box(modifier = modifier.wrapContentHeight()) {
        DockHaloBackdrop()

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(DockHeight)
            // 外投影（阴·外）：Dock 浮在页面之上。用专门一档色值而不是放大卡片阴影，
            // 后者的 12% 在 16dp 半径上会摊成一层灰雾，Dock 边缘反而变糊
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = DockFloatShadowAmbient,
                spotColor = DockFloatShadow,
            )
            .then(dockSurface)
            // 必须裁剪：`DockInnerShadowOverlay` 是**子节点**，会铺满整个矩形测量区。
            // 不裁剪它就会在胶囊外面露出四个黑色直角——D52 第一版的实际症状
            // （主人报「有黑色矩形」）。
            //
            // 只靠 `background(shape)` 不够：那只把**背景**剪成圆角，子节点照旧铺满矩形。
            // 放在整条修饰链的这里，对内容（内阴影、图标、文字、手势层）全部生效
            .clip(shape)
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
                        // 纯白不透明（D52）：雾面 Dock 本体是 #F7F7F7 + 顶部白渐变，
                        // 若小胶囊用 90% 半透白，它叠上去与本体几乎同色——选中项就消失了。
                        // 纯白在 #F7F7F7 上有 1.3% 的明度差 + 一圈外投影，才读得出"浮起一层"
                        Modifier
                            .shadow(
                                elevation = 3.dp,
                                shape = RoundedCornerShape(percent = 50),
                                clip = false,
                                ambientColor = DockFloatShadowAmbient,
                                spotColor = DockFloatShadow,
                            )
                            .background(
                                color = Color.White,
                                shape = RoundedCornerShape(percent = 50),
                            )
                    },
                ),
        )

        // 内阴影（阴·内）叠在背景之上、内容之下：它不该盖住图标与文字。
        // 放在 Row 之前 = 在 z 序上低于内容，不需要额外指定 zIndex
        DockInnerShadowOverlay()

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
}

/**
 * 外圈光晕（D52·2）。
 *
 * ## 它在解决什么
 *
 * 主人报「大胶囊总是和白色背景融为一体」。Dock 底色被对比度卡在 `#F0F0F0`——
 * 再深一档，未选中文字（`#6E6E6E`，12sp）就掉到 4.5:1 以下，那是拿可读性换轮廓。
 * 所以分离只能做在**Dock 外面**：一圈从 Dock 边缘向外衰减到透明的极淡暗。
 *
 * ## 为什么不是 `shadow`
 *
 * `Modifier.shadow` 有方向（往下）、边缘硬、且有截断阈值——它给的是"投影"，
 * 说明"离地有高度"；这里要的是**四周均匀**的环境遮蔽，说明"这里有一块东西"。
 * 两者都要，所以它们同时存在：`shadow` 负责高度，本层负责边界。
 *
 * ## 为什么不是 `border`
 *
 * 主人明确要求不加边框。`border` 是一条**等宽实线**；本层是**宽度 10dp 的渐变**，
 * 靠"向外衰减"让人感觉到边界，看不到任何一条线。
 *
 * ## 实现
 *
 * 不用 `drawBehind`（那画在 Dock 自己的矩形内，出不了边）；
 * 用一个铺满整个 Dock 区域、再往外 `outset` 的 `Canvas` 级矩形。
 * 画的时候先铺一层"Dock 形状的透明洞"是做不到的，所以改用
 * **环形渐变矩形**：直接画一块外扩圆角矩形，填充径向渐变
 * （中心透明、边缘暗），然后把 Dock 本体（不透明）盖在上面——
 * 视觉结果就是"从 Dock 边缘往外 10dp 的一圈柔和暗边"。
 */
@Composable
private fun DockHaloBackdrop() {
    // 绘制策略：画一块**外扩 HaloSpread 的圆角矩形**，用 `radialGradient`
    // 让中心几乎全透明、靠近边缘才开始变暗、最外圈回落到透明——
    // 这样从 Dock 边缘往外的那一圈才是一条"向外衰减的柔和暗环"。
    //
    // 用 `drawIntoCanvas` + PorterDuff 抠洞在这个场景下更准确，但代价是要处理
    // 硬件层与 saveLayer 的开销；这里用纯渐变已经足够：Dock 本体（不透明）
    // 会盖住渐变的内侧部分，剩下的可见区域恰好是外侧那圈。
    // `matchParentSize` 在这里拿不到（不在 BoxScope 内），所以用
    // `fillMaxWidth().height(DockHeight)` 显式对齐 Dock 本体——两者尺寸完全一致，
    // 光晕只从边界往外那 10dp 画出去
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(DockHeight)
            .drawBehind {
                val spread = DockHaloSpread.toPx()
                val outerWidth = size.width + spread * 2
                val outerHeight = size.height + spread * 2
                // 半径取外扩后矩形的一半宽高合成，保证渐变在四角也均匀
                val radius = kotlin.math.hypot(outerWidth / 2f, outerHeight / 2f)
                val innerRadius = (size.width / 2f).coerceAtLeast(1f)

                drawRoundRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            // 0 → 内边界：全透明（这块会被 Dock 本体盖住）
                            0f to Color.Transparent,
                            (innerRadius / radius) to Color.Transparent,
                            // 内边界往外一点：开始出现阴影
                            ((innerRadius / radius) * 0.86f + 0.14f) to DockHalo,
                            // 最外：回落到透明，避免一条硬边
                            1f to Color.Transparent,
                        ),
                        center = Offset(outerWidth / 2f, outerHeight / 2f),
                        radius = radius,
                    ),
                    topLeft = Offset(-spread, -spread),
                    size = Size(outerWidth, outerHeight),
                    cornerRadius = CornerRadius(size.height / 2f + spread),
                )
            },
    )
}

/** 外圈光晕的外扩距离。10dp：小于投影半径（16dp），保证它读起来是"边界"而不是"影子"。 */
private val DockHaloSpread = 10.dp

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

/**
 * 上下各一条极窄的内阴影（D52 的「阴·内」）。
 *
 * ## 为什么不用 `border`
 *
 * 主人明确要求「不要加边框」。`border` 画的是**一条实线**——哪怕只有 1dp、
 * 哪怕做成渐变，在近纯色的底上依然能看出「这里有一道线」。这里画的是两条
 * **向内衰减的窄渐变**，视觉上只留下「边缘略暗」，看不到任何一条线。
 *
 * ## 为什么顶边也要暗一点（虽然顶部有白高光）
 *
 * 顶部已经有一层纯白受光（`DockFrostHighlight`）。如果顶边再亮，白高光会「溢出去」，
 * 整条 Dock 看起来是一团发光的雾、没有边界。压一条极淡的暗边，正好把高光框在 Dock 内部。
 * 这是「阴阳」最容易被做错的一处：**亮点上面也要有一点暗**。
 *
 * ## 为什么它必须画在背景之上
 *
 * 它不能是 Dock 自己的 `background`（会被后续步骤覆盖），也不该用 `Modifier.drawBehind`
 * （同样在背景之下）。所以它是一层独立子节点。
 *
 * **第一版这里出过一个真 bug**：当时用「两个 `Spacer` + `background(Brush)` 铺满」，
 * 而 Dock 外层只有 `background(shape)`（只剪背景、不剪子节点），于是胶囊外面露出
 * **四个黑色直角**——主人报的「有黑色矩形」就是它。
 *
 * ## 现在的双保险
 *
 * 1. Dock 外层已有 `clip(shape)`（D52 修复）；
 * 2. 本层只画两条窄带，**不依赖外层裁剪**——将来谁把 `clip` 挪走也不会再漏色块。
 *
 * 两层都做，是因为这个缺陷对用户来说「整个导航栏变成一块黑方块」，代价太大。
 */
@Composable
private fun DockInnerShadowOverlay() {
    // 只在**底边**画一条内阴影（D52·2）。
    //
    // 第一版这里上下各画一条，结果顶边那条在纯白页面上像"大胶囊上方有一条黑阴影"
    // ——主人报的第一个问题的直接原因。顶部本来就该受光，没有任何理由在那里压暗。
    //
    // 用 `drawBehind` 而不是「Spacer + background 铺满」：后者要先把整块矩形涂上色，
    // 一旦外层漏了 `clip` 就露出黑直角（D52 第一版踩过）。`drawBehind` 只画那一条窄带，
    // **不依赖裁剪**。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val bottomHeight = DockInnerShadowBottom.toPx()

                // 底边：用 S 形曲线（先慢后快再收）而不是线性渐变，
                // 线性的"底部一条暗带"读起来像描边，S 形读起来像厚度
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.62f to DockFrostInnerShade.copy(alpha = 0.45f),
                            1f to DockFrostInnerShade,
                        ),
                        startY = size.height - bottomHeight,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, size.height - bottomHeight),
                    size = Size(size.width, bottomHeight),
                )
            },
    )
}

/**
 * 底边内阴影宽度。
 *
 * 14dp 而不是第一版的 18dp：18dp 在 64dp 高的胶囊上占了近三成，读起来像"下沿积了一层灰"；
 * 14dp 刚好覆盖圆角的过渡区（50% 圆角半径 32dp，14dp 处的水平内缩约 3dp），
 * 不越过视觉重心。
 */
private val DockInnerShadowBottom = 14.dp
