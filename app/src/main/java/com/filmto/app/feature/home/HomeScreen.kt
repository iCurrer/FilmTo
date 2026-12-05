package com.filmto.app.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageEmphasis
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.rememberDockOccupiedHeight
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.HomeSummary
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.feature.home.component.AssignToRollSheet
import com.filmto.app.feature.home.component.HomeTopBar
import com.filmto.app.feature.home.component.InfinitePhotoCanvas
import com.filmto.app.feature.home.component.StaggeredPhotoGrid
import com.filmto.app.feature.home.component.rememberStaggeredGridState
import com.filmto.app.feature.home.component.rememberWorldCanvasState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.time.LocalDate
import java.time.ZoneOffset

private val FabSize = 48.dp

/**
 * 单次最多选择的张数。
 *
 * 上限不是为了限制功能，而是为了让单次导入的耗时与内存可控：
 * 一次 200 张的复制与缩略图生成会让用户以为应用卡死，也没有进度可看（M1 尚未做进度条）。
 */
private const val MAX_IMPORT_ITEMS = 30

/**
 * 首页（无状态）。
 *
 * 结构对应 DESIGN_BASELINE §10 的六个区块。Screen 只接收 UiState 与事件回调，
 * 不发请求、不做业务判断，因此任意状态都能被 @Preview 直接渲染。
 *
 * **容器边界（D22 / D25 / D27 / D28 / D36）**：倾斜是**每张照片自己的姿态**，挂在卡片自身的
 * `graphicsLayer` 上。FAB 与 Snackbar 是 `Box` 里的浮层兄弟节点、一律水平。
 *
 * **Dock 不在这里（D43）**：它由 `FilmtoApp` 的 shell 统一渲染，首页只是**给 Dock 让位**。
 * 以前它在本文件的 `Box` 里，胶卷页要显示同一条底栏就只能复制一遍——而"看起来一样"
 * 的复制品必然不一样（白霜、投影、胶囊弹簧）。现在首页交出 Dock，只保留
 * 「内容底部留白 + FAB 上浮 + Snackbar 让位」这三处依赖它的尺寸。
 *
 * 顶栏（标题区 + 统计条）曾经是照片墙的 `Column` 兄弟，D36 改成了**浮层**：
 * 照片墙铺满整屏、从顶栏底下穿过去，顶栏用渐变玻璃把它糊掉。改回 `Column` 会让
 * 照片永远滚不到标题后面，「标题实白、越往下越透明」就画不出来了。
 *
 * ## 照片墙按设置分两种（D29）
 *
 * - 普通模式（`LayoutMode.STAGGERED`，默认）：`LazyVerticalStaggeredGrid` 两列，
 *   每张照片只出现一次、能滚到底。整齐是它的目的，所以不旋转。
 * - 无界模式（`LayoutMode.UNBOUNDED`）：四向可拖的无限画布，
 *   每张照片独占一个世界单元（D32 单张散布），坐标由 `InfiniteCollageGeometry`
 *   在世界坐标里算，照片有限但循环出现。
 *
 * 两者共用同一个 [PhotoCardItem]，切换模式时卡片视觉不变，只是排布换了。
 * 照片少于 [LayoutMode.UNBOUNDED_MIN_PHOTOS] 张时，无界模式会自动退回普通模式：
 * 少图库下重复会挤在一屏里，用户会以为重复导入了。
 *
 * 不要再给整个网格加统一 `rotationZ`（旧 D20，已作废）：那会让所有卡片倾角一致，
 * 读起来像"拍歪的网格截图"。
 *
 * @param onPhotoClick 点击卡片后的导航动作。**导航属于宿主职责**，所以走参数而不走
 *   [HomeEvent]：ViewModel 不该知道路由，否则它就得持有一个"页面去哪"的知识，
 *   而这个知识只有 `FilmtoApp` 才知道。
 * @param onOpenSettings 打开设置页。同理走参数。
 * @param glassBackdrop Dock 的毛玻璃采样源（D43，由 shell 持有）。
 *   首页必须把照片墙注册成它的 source（`hazeSource`），否则 Dock 采不到像素，
 *   会退化成一整块白板而不是玻璃。
 * @param canvasInteraction 无界画布"正在动"的信号（D43，由 shell 持有）。
 *   画布一动 Dock 就要收紧模糊，而 Dock 已经不在本页，所以这个标记必须由上层保管。
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    onPhotoClick: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onCreateRoll: () -> Unit,
    glassBackdrop: HazeState,
    canvasInteraction: MutableState<Boolean>,
    snackbarHostState: SnackbarHostState,
    assignSheet: AssignSheetUiState = AssignSheetUiState.Hidden,
    rollChoices: List<FilmRollSummary> = emptyList(),
    onPickRoll: (Long) -> Unit = {},
    onDismissAssignSheet: () -> Unit = {},
    onCreateRollForBatch: (List<Long>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 悬浮元素（FAB / Snackbar）都要避开 Dock 与系统导航区。
    // 这个高度只有一处算法（core 的 rememberDockOccupiedHeight），
    // 各页自己算的话，多一个页面就多一次"最后一张卡被压住"的机会
    val dockOccupiedHeight = rememberDockOccupiedHeight()

    // 顶栏实测高度（D36）。首帧为 0，由 HomeTopBar 布局后上报。
    //
    // 一条数据供两处使用：内容层的顶部让位（像素→dp），以及顶栏玻璃的
    // `progressive` 渐变长度（要像素）。两处必须同源——分别估算的话，
    // 大字体下会差出 20dp 以上，表现为「第一排照片被顶栏盖住一条边」。
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeight = with(LocalDensity.current) { topBarHeightPx.toDp() }

    // 毛玻璃采样源由 shell 下发（D43）：Dock 已不在本页，它采样的是"当前一级页面
    // 画出来的像素"。首页的职责是把照片墙注册成 source——没有 hazeSource 标记时
    // 采样为空，Dock 会退化成一整块白板而不是玻璃。
    val hazeState = glassBackdrop

    // 画布在动的时候标记为 true（D33）。Dock 据此收紧模糊：画布一动，
    // hazeSource 每帧重绘，30dp 模糊就要每帧重算一遍，那是拖动时最稳定的一份 GPU 开销。
    // 状态由 shell 持有（D43）：Dock 在那一层，本页只负责写。
    // 用 MutableState 而不是 `by`：HomeScreen 自己不读它的值，
    // 所以 Dock 的开关不会连带整页重组（重组会让画布的 modifier 链重建）
    val canvasInteracting = canvasInteraction
    val onCanvasInteraction: (Boolean) -> Unit = remember {
        { active -> canvasInteracting.value = active }
    }

    // 世界种子与视口偏移（D33）。放在这一层而不是画布内部：
    // 画布在模式分支里，切一次模式就离开组合一次，内部状态会被一并丢弃
    val canvasState = rememberWorldCanvasState()

    // 提到这一层而不是放在下面的条件分支里：写在分支内的话，切到无界模式再切回来，
    // 分支重建会把滚动位置丢掉，用户回来发现自己被弹回第一张
    val gridState = rememberStaggeredGridState()

    // 空库时，空态里已经有一个「导入照片」主按钮；再叠一个 FAB 就是同屏两个同义 CTA，
    // 用户会犹豫该点哪个。空态保留按钮、隐去 FAB。
    val showImportFab = !(state is HomeUiState.Content && state.cards.isEmpty())

    // Photo Picker：不需要任何存储权限（D05），系统代理选择，用户取消则不产生任何回调数据
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_IMPORT_ITEMS),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onEvent(HomeEvent.ImportUris(uris.map { uri -> uri.toString() }))
        }
    }
    val requestImport: () -> Unit = {
        importLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // ---- 内容层：铺满整屏 ----
        //
        // 改造前这里是 `Column(statusBarsPadding)`，标题区 / 统计条 / 照片墙是三个兄弟，
        // 照片墙的可用高度被顶栏吃掉，永远滚不到标题后面（D36）。现在内容层铺满全屏、
        // 顶栏改成浮层，照片从顶栏底下穿过去并被渐变玻璃糊掉。
        //
        // 顶部让位用实测值而不是常量：fontScale 2.0 时统计条会从 68dp 涨到 90dp 以上。
        // 首帧 topBarHeightPx 还是 0，会有一帧照片顶到状态栏，下一帧即修正——不可见。
        when (state) {
            // 三态都留出 Dock 的占位：否则在小屏或大字体的设备上，
            // 空态按钮与「重试」会被悬浮 Dock 压住一半
            HomeUiState.Loading -> LoadingState(
                descriptionRes = R.string.home_loading_a11y,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topBarHeight, bottom = dockOccupiedHeight),
            )

            HomeUiState.Failed -> MessageState(
                titleRes = R.string.home_error_title,
                descriptionRes = R.string.home_error_description,
                actionLabelRes = R.string.home_error_action,
                onAction = { onEvent(HomeEvent.RetryClick) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topBarHeight, bottom = dockOccupiedHeight),
            )

            is HomeUiState.Content -> {
                if (state.cards.isEmpty()) {
                    MessageState(
                        titleRes = R.string.home_empty_title,
                        descriptionRes = R.string.home_empty_description,
                        actionLabelRes = R.string.home_empty_action,
                        onAction = requestImport,
                        // 空库是唯一"需要用户立刻做一件事"的状态，用实心按钮
                        emphasis = MessageEmphasis.PRIMARY,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topBarHeight, bottom = dockOccupiedHeight),
                    )
                } else {
                    // 少图库即使选了无界也走普通模式：重复会挤在一屏内，看起来像重复导入
                    val useUnbounded = state.layoutMode == LayoutMode.UNBOUNDED &&
                        LayoutMode.supportsUnbounded(state.cards.size)

                    if (useUnbounded) {
                        // 无界画布本来就是全屏的无限世界，不需要顶部让位：
                        // 世界里的照片本来就该出现在顶栏底下
                        InfinitePhotoCanvas(
                            cards = state.cards,
                            state = canvasState,
                            onPhotoClick = onPhotoClick,
                            onInteractionChange = onCanvasInteraction,
                            modifier = Modifier
                                .fillMaxSize()
                                .hazeSource(hazeState),
                        )
                    } else {
                        StaggeredPhotoGrid(
                            cards = state.cards,
                            state = gridState,
                            contentTopPadding = topBarHeight,
                            contentBottomPadding = dockOccupiedHeight + 16.dp,
                            onPhotoClick = onPhotoClick,
                            glassBackdrop = hazeState,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        // ---- 顶栏浮层 ----
        // summary 只在 Content 态有值：载入中 / 失败态没有数字，顶栏自己变矮，
        // 内容层的顶部让位跟着变，不需要额外的状态标志
        HomeTopBar(
            summary = (state as? HomeUiState.Content)?.summary,
            glassBackdrop = hazeState,
            heightPx = topBarHeightPx,
            onHeightChanged = { topHeight -> topBarHeightPx = topHeight },
            // 搜索是二级页面，路由归宿主（D49）。以前这里走 HomeEvent.SearchClick，
            // 只会弹一句"该功能将在后续版本接入"
            onSearchClick = onOpenSearch,
            onSettingsClick = onOpenSettings,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        if (showImportFab) {
            QuickAddButton(
                onCreateRoll = onCreateRoll,
                onImport = requestImport,
                snackbarHostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = dockOccupiedHeight + 12.dp),
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // 让出 FAB：两者原本用同一个 bottom，Snackbar 会在 FAB 出现时直接盖住它
                .padding(horizontal = 16.dp)
                .padding(bottom = dockOccupiedHeight + FabSize + 12.dp),
        )
    }

    // 导入后归卷（D56）：弹层只在 Showing 时组合，Hidden 不留任何状态
    if (assignSheet is AssignSheetUiState.Showing) {
        AssignToRollSheet(
            rolls = rollChoices,
            photoCount = assignSheet.photoIds.size,
            onPick = onPickRoll,
            onCreateNew = { onCreateRollForBatch(assignSheet.photoIds) },
            onDismiss = onDismissAssignSheet,
        )
    }
}

/**
 * 首页悬浮「＋」的快捷菜单（D42）。
 *
 * ## 为什么不是三个并排的 FAB
 *
 * 三个常驻按钮会一直占着照片画布的右下角，而首页的主视觉是无界画布。
 * 一个「＋」展开菜单，收起时只占一个 56dp 圆。
 *
 * ## 为什么用 `DropdownMenu` 而不是 BottomSheet
 *
 * 快捷菜单是三个短动作，不是一次"选择"（选择器需要搜索、分类、缩略图）。
 * BottomSheet 会盖住半屏照片，而这张照片可能正是用户想导入的那张。
 *
 * ## 「新建影集」为什么点了只提示
 *
 * 影集模块还没做（D-3 登记）。菜单里保留这一项是为了让用户看到"这个 App 有影集"，
 * 但点了必须给出真实解释——直接跳到一个空页面比一句提示更糟。
 */
@Composable
private fun QuickAddButton(
    onCreateRoll: () -> Unit,
    onImport: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val albumPending = stringResource(R.string.home_quick_album_pending)

    Box(modifier = modifier) {
        ImportButton(onClick = { expanded = true })
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_quick_import)) },
                onClick = {
                    expanded = false
                    onImport()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_quick_roll)) },
                onClick = {
                    expanded = false
                    onCreateRoll()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_quick_album)) },
                onClick = {
                    expanded = false
                    scope.launch { snackbarHostState.showSnackbar(albumPending) }
                },
            )
        }
    }
}

/** 56dp 黑色实心 FAB。强调靠实心与尺寸，不靠颜色（D01）。 */
@Composable
private fun ImportButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        modifier = modifier,
        onClick = onClick,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = stringResource(R.string.home_import),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Preview(name = "首页 · 空态", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 860)
@Composable
private fun HomeScreenEmptyPreview() {
    FilmtoTheme {
        HomeScreen(
            state = HomeUiState.Content(summary = HomeSummary.Zero, cards = emptyList()),
            onEvent = {},
            onPhotoClick = {},
            onOpenSettings = {},
            onOpenSearch = {},
            onCreateRoll = {},
            // 预览里没有 shell 下发，就地造一份：Dock 不在这一页，
            // 这两个参数只影响"照片墙会不会被采到模糊"
            glassBackdrop = rememberHazeState(),
            canvasInteraction = remember { mutableStateOf(false) },
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

/**
 * 有内容时的版式校准预览。
 *
 * 这里的样例卡片**只存在于 Preview**，不进生产代码、也不进数据库（AGENTS.md 禁止编造业务实体）。
 * 它的用途是让你在没有真机的时候，也能在 Studio 里核对列宽、卡片高度、文字叠层与 Dock 占位。
 *
 * `thumbnailPath` 故意留空：没有图片时卡片显示 `surfaceVariant` 灰底，
 * 正好露出「图片缺失时界面长什么样」——这个状态在真机上一定会遇到。
 */
@Preview(name = "首页 · 有内容", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 860)
@Composable
private fun HomeScreenContentPreview() {
    val shotAt = LocalDate.of(2026, 11, 20)
        .atStartOfDay(ZoneOffset.systemDefault())
        .toInstant()
        .toEpochMilli()
    val cards = listOf(
        PhotoCard(
            id = 1,
            thumbnailPath = "",
            width = 1200,
            height = 1500,
            filmStockLabel = "Kodak Portra 400",
            shotAt = shotAt,
            locationText = "上海",
            frameNo = 12,
        ),
        PhotoCard(
            id = 2,
            thumbnailPath = "",
            width = 1200,
            height = 960,
            filmStockLabel = "Ilford HP5 Plus",
            shotAt = shotAt,
            locationText = null,
            frameNo = 20,
        ),
        // 三个元数据全空 + 全景比例：验证「不画渐变」与「宽高比夹取」两条规则
        PhotoCard(
            id = 3,
            thumbnailPath = "",
            width = 6000,
            height = 1000,
            filmStockLabel = null,
            shotAt = null,
            locationText = null,
            frameNo = null,
        ),
    )
    FilmtoTheme {
        HomeScreen(
            state = HomeUiState.Content(
                summary = HomeSummary(shotRollCount = 3, photoCount = 42, cameraCount = 2),
                cards = cards,
            ),
            onEvent = {},
            onPhotoClick = {},
            onOpenSettings = {},
            onOpenSearch = {},
            onCreateRoll = {},
            // 预览里没有 shell 下发，就地造一份：Dock 不在这一页，
            // 这两个参数只影响"照片墙会不会被采到模糊"
            glassBackdrop = rememberHazeState(),
            canvasInteraction = remember { mutableStateOf(false) },
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}
