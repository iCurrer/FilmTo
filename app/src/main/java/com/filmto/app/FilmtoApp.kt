package com.filmto.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.BackHandler
import com.filmto.app.core.di.AppContainer
import com.filmto.app.core.ui.component.DockMargin
import com.filmto.app.core.ui.component.FilmtoDock
import com.filmto.app.core.ui.component.labelRes
import com.filmto.app.core.ui.component.rejectMessageRes
import com.filmto.app.core.ui.component.rememberDockOccupiedHeight
import com.filmto.app.core.ui.component.messageArgs
import com.filmto.app.core.ui.component.messageRes
import com.filmto.app.core.ui.navigation.AppTab
import com.filmto.app.core.ui.navigation.DockRoutes
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.feature.album.AlbumScreen
import com.filmto.app.feature.detail.PhotoDetailEffect
import com.filmto.app.feature.detail.PhotoDetailScreen
import com.filmto.app.feature.detail.PhotoDetailViewModel
import com.filmto.app.feature.edit.PhotoEditEffect
import com.filmto.app.feature.edit.PhotoEditScreen
import com.filmto.app.feature.edit.PhotoEditViewModel
import com.filmto.app.feature.edit.messageArg
import com.filmto.app.feature.edit.messageRes
import com.filmto.app.feature.film.FilmRollDetailScreen
import com.filmto.app.feature.film.FilmRollDetailViewModel
import com.filmto.app.feature.film.FilmRollListScreen
import com.filmto.app.feature.film.FilmRollListViewModel
import com.filmto.app.feature.film.RollCreateEffect
import com.filmto.app.feature.film.RollCreateScreen
import com.filmto.app.feature.film.RollCreateViewModel
import com.filmto.app.feature.film.messageArgs
import com.filmto.app.feature.device.DeviceEditScreen
import com.filmto.app.feature.device.DeviceEditViewModel
import com.filmto.app.feature.device.DeviceListScreen
import com.filmto.app.feature.device.DeviceListUiState
import com.filmto.app.feature.device.DeviceListViewModel
import com.filmto.app.feature.device.isSuccess
import com.filmto.app.feature.device.messageRes
import com.filmto.app.feature.film.messageRes
import com.filmto.app.feature.home.HomeEffect
import com.filmto.app.feature.home.HomeScreen
import com.filmto.app.feature.home.HomeViewModel
import com.filmto.app.feature.inventory.InventoryScreen
import com.filmto.app.feature.inventory.InventoryViewModel
import com.filmto.app.feature.inventory.messageRes
import com.filmto.app.feature.more.MoreScreen
import com.filmto.app.feature.search.PhotoSearchScreen
import com.filmto.app.feature.search.PhotoSearchViewModel
import com.filmto.app.feature.settings.SettingsScreen
import com.filmto.app.feature.settings.SettingsViewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/**
 * 应用根 Composable：负责「取容器 → 取 ViewModel → 收集状态与副作用 → 下发事件」，
 * 以及**唯一的导航表**（ARCHITECTURE R6）。
 *
 * ## 路由方式（D21 起手工路由，D43 分成两级）
 *
 * 仍然不用 navigation-compose：没有深链、返回栈最多一层、可选参数只有一个 id。
 * 引它要换来一整套 route 字符串约定、参数序列化和需要学习的状态机，收益仍是零。
 *
 * D43 起路由分两层，因为「底部 Dock」只属于一级页面：
 *
 * | 层 | 路由 | Dock | 返回方式 |
 * | --- | --- | --- | --- |
 * | 一级 | `home` · `film` | **有**（shell 渲染） | 点 Dock 切 tab |
 * | 二级 | `photo-detail` · `photo-edit` · `settings` · `roll-create` · `roll-detail` | 无 | 顶栏返回箭头 / 系统返回 |
 *
 * 「胶卷库是 tab 还是详情页」这个问题在 D40 被答成了详情页（全屏 + 返回箭头 + 没有 Dock），
 * 结果是用户点底栏「胶卷」时底栏整个消失、多出一个"返回首页"的箭头。底栏的语义是
 * **平级切换**，不是进栈——所以 Dock 被提到这一层，由 shell 在 `isTopLevelRoute` 时渲染，
 * 一级页面自己不再画导航栏（画了就是第二条，永远长得不一样）。
 *
 * ## 为什么 Dock 必须在这里而不是各页各画一条
 *
 * 切 tab 时胶囊要**从旧格滑到新格**。各页各画一条的话，新页面第一帧的胶囊已经在
 * 目标格上，看起来像"跳过去的"；而且玻璃会先白一帧（新实例的 `HazeState` 还没采到像素）。
 * 同一个实例、跨路由存活，这两个问题一起消失。
 *
 * `saveableStateHolder` 不是可选项：二级页面返回后，一级页面的滚动位置与
 * 无界画布的世界坐标必须还在原位。直接 if/else 切换会让上一页离开组合、
 * 状态被丢弃，用户点开第 30 张照片再返回就被弹回顶部。
 *
 * 一级页面的 key 就是路由名（`home` / `film`），所以**切 tab 也不会丢**：
 * 首页滚到第 40 张、去胶卷库翻两屏、再切回来，照片墙还在第 40 张。
 */
@Composable
fun FilmtoApp() {
    val container = rememberContainer()
    val stateHolder = rememberSaveableStateHolder()
    var route by rememberSaveable { mutableStateOf(ROUTE_HOME) }
    var openedPhotoId by rememberSaveable { mutableLongStateOf(-1L) }
    var openedRollId by rememberSaveable { mutableLongStateOf(-1L) }
    // 照片详情从哪来（首页 / 胶卷详情）。路由是单层的，返回目标只能靠这个记住——
    // 从胶卷详情点开某一张扫描图，返回时回到那一卷才对；一律回首页会让用户
    // 每次都要重新找一遍自己在看哪一卷（同 rollCreateOrigin 的理由）
    var photoDetailOrigin by rememberSaveable { mutableStateOf(ROUTE_HOME) }
    // 建卷页从哪来（列表 / 首页）。路由是单层的，返回目标只能靠这个记住——
    // 否则从首页进去建卷，退回时会落在胶卷列表，用户会以为自己走错了页面
    var rollCreateOrigin by rememberSaveable { mutableStateOf(ROUTE_HOME) }
    // 设备编辑页从哪来、编辑的是哪一台（D51）。-1 表示"新增"
    var deviceEditOrigin by rememberSaveable { mutableStateOf(ROUTE_DEVICES) }
    var openedDeviceId by rememberSaveable { mutableLongStateOf(NO_DEVICE) }
    // 导入后归卷（D56）：从首页弹层选「新建一卷」时，这批照片 id 要跨页面带到建卷页，
    // 建完自动落位。只在跳转那一刻有值，建完即清。
    // 不用 rememberSaveable：List<Long> 不是 Bundle 可存类型。旋转丢它的代价
    // 只是「这卷建完不自动归卷」，比恢复时抛异常轻得多。
    var pendingAssignPhotoIds by remember { mutableStateOf(emptyList<Long>()) }
    // 照片详情的"会话号"（D61）：只用于 SaveableStateProvider 的 key。
    // 从首页 / 胶卷 / 搜索打开一张新照片时 +1，页面从干净状态开始；
    // 在帧条里换同卷照片时不 +1，详情页组合不重建，避免整页闪一下。
    var photoDetailSession by rememberSaveable { mutableLongStateOf(0L) }
    val openPhotoDetail: (Long, String) -> Unit = { photoId, origin ->
        openedPhotoId = photoId
        photoDetailOrigin = origin
        photoDetailSession += 1
        route = ROUTE_PHOTO_DETAIL
    }
    // 建卷 → 详情的一次性提示（D56 归卷结果）。显示完由详情路由清掉
    var detailFlashMessage by rememberSaveable { mutableStateOf<String?>(null) }

    // ---- 全局导航的三件东西（D43）----
    //
    // hazeState：Dock 的玻璃采样源。由 shell 持有并发给当前一级页面，
    //   页面把它挂到会滚到 Dock 底下的内容上（`hazeSource`）。两边必须同一个实例，
    //   否则 Dock 采的是一个没人写过的 state，玻璃会变成一块白板。
    val hazeState = rememberHazeState()
    // dockInteraction：一级页面的内容"正在动"（目前只有首页无界画布会置 true）。
    //   画布一动就关掉 Dock 的镜面高光与色散——每帧重采样的成本最不划算。
    val dockInteraction = remember { mutableStateOf(false) }
    // 切 tab / 返回时复位：用户可能在首页拖动画布时点了 Dock（拖动结束才触发点击，
    // 但画布可能仍在惯性滑行），不复位的话胶卷库的 Dock 会一直停在紧凑态。
    LaunchedEffect(route) { dockInteraction.value = false }

    // 导航层反馈（D52 审计）：D51 之后三个 tab 都有落点，D60 影集空壳页也有落点，
    // 所以 `dockSnackbar` 再没有"该功能待接入"可弹了。保留这条通道是因为它属于 shell
    // ——将来「更多」里的未完成模块仍要在这里说话，而不是各自页面各弹一条
    val dockSnackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val dockOccupiedHeight = rememberDockOccupiedHeight()

    // 二级页面集合见 `DockRoutes.isSecondary`：抽成纯函数是因为"漏一个"的表现是
    // 「二级页面上多出一条 Dock」或「一级页面没有 Dock」，两种都只有真机才发现，
    // 而它是可以纯逻辑单测的（`DockRoutesTest`）
    val isSecondaryRoute = DockRoutes.isSecondary(route)

    Box(modifier = Modifier.fillMaxSize()) {
        when (route) {
            ROUTE_PHOTO_DETAIL -> stateHolder.SaveableStateProvider(key = "$ROUTE_PHOTO_DETAIL$photoDetailSession") {
                PhotoDetailRoute(
                    container = container,
                    photoId = openedPhotoId,
                    // 返回来源页：照片墙与帧网格都靠 Room 的 Flow 自己更新，不需要额外通知
                    onBack = { route = photoDetailOrigin },
                    onEdit = { route = ROUTE_PHOTO_EDIT },
                    // 帧条切换照片：只换 id，不换路由。返回目标仍是来源页，
                    // 编辑入口也会自然读到新的 openedPhotoId
                    onOpenPhoto = { openedPhotoId = it },
                )
            }

            // 编辑页的返回目标是详情页，不是首页：用户从详情进来，退出就该回到原处
            ROUTE_PHOTO_EDIT -> stateHolder.SaveableStateProvider(key = "$ROUTE_PHOTO_EDIT$openedPhotoId") {
                PhotoEditRoute(
                    container = container,
                    photoId = openedPhotoId,
                    onBack = { route = ROUTE_PHOTO_DETAIL },
                )
            }

            // 设备库（D51）：从「更多」进入，是二级页面——它不该占 Dock 的位置
            ROUTE_DEVICES -> stateHolder.SaveableStateProvider(key = ROUTE_DEVICES) {
                DeviceListRoute(
                    container = container,
                    onCreate = {
                        deviceEditOrigin = ROUTE_DEVICES
                        openedDeviceId = NO_DEVICE
                        route = ROUTE_DEVICE_EDIT
                    },
                    onOpen = { deviceId ->
                        deviceEditOrigin = ROUTE_DEVICES
                        openedDeviceId = deviceId
                        route = ROUTE_DEVICE_EDIT
                    },
                    onBack = { route = ROUTE_MORE },
                    glassBackdrop = hazeState,
                )
            }

            ROUTE_DEVICE_EDIT -> stateHolder.SaveableStateProvider(key = "$ROUTE_DEVICE_EDIT$openedDeviceId") {
                DeviceEditRoute(
                    container = container,
                    deviceId = openedDeviceId,
                    onBack = { route = deviceEditOrigin },
                )
            }

            // 搜索结果点开照片，返回要回到搜索结果——「刚刚搜出来的那一屏」比首页更有用。
            // 复用 photoDetailOrigin，不新增第二个来源变量（两者语义相同：详情页从哪来）
            ROUTE_SEARCH -> stateHolder.SaveableStateProvider(key = ROUTE_SEARCH) {
                PhotoSearchRoute(
                    container = container,
                    onBack = { route = ROUTE_HOME },
                    onOpenPhoto = { photoId -> openPhotoDetail(photoId, ROUTE_SEARCH) },
                )
            }

            // 影集是一级页面（D60）：目前只有空壳，但骨架与另外三个一级页一致
            ROUTE_ALBUM -> stateHolder.SaveableStateProvider(key = ROUTE_ALBUM) {
                AlbumScreen(glassBackdrop = hazeState)
            }

            // 「更多」是一级页面（D51）：它有 Dock，没有返回箭头
            ROUTE_MORE -> stateHolder.SaveableStateProvider(key = ROUTE_MORE) {
                MoreScreen(
                    onOpenDevices = { route = ROUTE_DEVICES },
                    onOpenInventory = { route = ROUTE_INVENTORY },
                    glassBackdrop = hazeState,
                )
            }

            ROUTE_INVENTORY -> stateHolder.SaveableStateProvider(key = ROUTE_INVENTORY) {
                InventoryRoute(
                    container = container,
                    onBack = { route = ROUTE_MORE },
                    glassBackdrop = hazeState,
                )
            }

            ROUTE_SETTINGS -> stateHolder.SaveableStateProvider(key = ROUTE_SETTINGS) {
                SettingsRoute(
                    container = container,
                    onBack = { route = ROUTE_HOME },
                )
            }

            // 一级页面：没有返回箭头，Dock 由下面的 shell 渲染
            ROUTE_FILM -> stateHolder.SaveableStateProvider(key = ROUTE_FILM) {
                FilmRollListRoute(
                    container = container,
                    onCreateRoll = {
                        rollCreateOrigin = ROUTE_FILM
                        route = ROUTE_ROLL_CREATE
                    },
                    onOpenRoll = { rollId ->
                        openedRollId = rollId
                        route = ROUTE_ROLL_DETAIL
                    },
                    glassBackdrop = hazeState,
                )
            }

            // 建卷页的返回目标是胶卷列表，不是首页：用户从列表进来，退出就该回到列表
            ROUTE_ROLL_CREATE -> stateHolder.SaveableStateProvider(key = ROUTE_ROLL_CREATE) {
                RollCreateRoute(
                    container = container,
                    pendingAssignPhotoIds = pendingAssignPhotoIds,
                    onBack = {
                        pendingAssignPhotoIds = emptyList()
                        route = rollCreateOrigin
                    },
                    // 创建成功进详情页（D42）：用户刚建完一卷，下一步就是看这卷或往里导照片。
                    // 退回列表也说得通，但那一屏只多了一张卡片，等于什么都没发生。
                    onCreated = { rollId, message ->
                        pendingAssignPhotoIds = emptyList()
                        detailFlashMessage = message
                        openedRollId = rollId
                        route = ROUTE_ROLL_DETAIL
                    },
                )
            }

            // 详情只能从胶卷列表或建卷页进入，两条路的返回都是胶卷库
            ROUTE_ROLL_DETAIL -> stateHolder.SaveableStateProvider(key = "$ROUTE_ROLL_DETAIL$openedRollId") {
                FilmRollDetailRoute(
                    container = container,
                    rollId = openedRollId,
                    flashMessage = detailFlashMessage,
                    onFlashShown = { detailFlashMessage = null },
                    onBack = { route = ROUTE_FILM },
                    onOpenPhoto = { photoId -> openPhotoDetail(photoId, ROUTE_ROLL_DETAIL) },
                )
            }

            else -> stateHolder.SaveableStateProvider(key = ROUTE_HOME) {
                HomeRoute(
                    container = container,
                    onPhotoClick = { clickedId ->
                        // 从首页进照片详情，返回就回首页（默认值即首页，这里显式重置，
                        // 避免上一次从胶卷详情进来留下的来源还生效）
                        openPhotoDetail(clickedId, ROUTE_HOME)
                    },
                    onOpenSettings = { route = ROUTE_SETTINGS },
                    onOpenSearch = { route = ROUTE_SEARCH },
                    onCreateRoll = {
                        rollCreateOrigin = ROUTE_HOME
                        pendingAssignPhotoIds = emptyList()
                        route = ROUTE_ROLL_CREATE
                    },
                    onCreateRollForBatch = { photoIds ->
                        rollCreateOrigin = ROUTE_HOME
                        pendingAssignPhotoIds = photoIds
                        route = ROUTE_ROLL_CREATE
                    },
                    glassBackdrop = hazeState,
                    canvasInteraction = dockInteraction,
                )
            }
        }

        // ---- 全局 Dock：只在两级结构里的"一级"渲染 ----
        if (!isSecondaryRoute) {
            FilmtoDock(
                selected = when (route) {
                    ROUTE_ALBUM -> AppTab.ALBUM
                    ROUTE_FILM -> AppTab.FILM
                    ROUTE_MORE -> AppTab.MORE
                    else -> AppTab.HOME
                },
                onSelect = { tab ->
                    when (tab) {
                        AppTab.HOME -> route = ROUTE_HOME
                        // D60：影集先做空壳页，点进去能看见"还没有"，而不是点了没反应
                        AppTab.ALBUM -> route = ROUTE_ALBUM
                        AppTab.FILM -> route = ROUTE_FILM
                        // 「更多」页还没做。点了没反应会被当成 bug，
                        // 说清楚"还没做"才是诚实的状态
                        // D51：「更多」有落点了——它是设备库等资料库模块的容器
                        AppTab.MORE -> route = ROUTE_MORE
                    }
                },
                glassBackdrop = hazeState,
                interacting = dockInteraction,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = DockMargin)
                    // Dock 是浮层，不参与内容区的 padding 分配：导航区 inset 必须自己吃掉，
                    // 否则系统手势条会压住整条 Dock
                    .navigationBarsPadding(),
            )

            // 全局提示贴着 Dock 上沿：这是导航层的反馈，不该跑到 FAB 那一层去
            SnackbarHost(
                hostState = dockSnackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = dockOccupiedHeight + 8.dp),
            )
        }
    }
}


@Composable
private fun HomeRoute(
    container: AppContainer,
    onPhotoClick: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onCreateRoll: () -> Unit,
    onCreateRollForBatch: (List<Long>) -> Unit,
    glassBackdrop: HazeState,
    canvasInteraction: MutableState<Boolean>,
) {
    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(container))
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val assignSheet by homeViewModel.assignSheet.collectAsStateWithLifecycle()
    val rollChoices by homeViewModel.rollChoices.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    // 用 LocalResources 而不是 LocalContext.getString：后者不随配置变化重建，
    // 切换语言后会拿到旧文案（lint 的 LocalContextGetResourceValueCall）
    val resources = LocalResources.current

    // 副作用在 LaunchedEffect 里消费，不放 UiState：状态会在旋屏时重放，提示会重复弹出
    LaunchedEffect(homeViewModel, resources) {
        homeViewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowMessage ->
                    snackbarHostState.showSnackbar(
                        resources.getString(effect.messageRes, *effect.args.toTypedArray()),
                    )

                // 导入完成（D56）：提示语带「归卷」动作，点它才打开目标卷选择。
                // 动作按钮而不是直接弹层——用户可能想先看看导入了什么。
                is HomeEffect.PromptAssign -> {
                    val outcome = snackbarHostState.showSnackbar(
                        message = resources.getString(
                            effect.messageRes,
                            *effect.args.toTypedArray(),
                        ),
                        actionLabel = resources.getString(R.string.home_import_assign_action),
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                    if (outcome == SnackbarResult.ActionPerformed) {
                        homeViewModel.openAssignSheet(effect.photoIds)
                    }
                }
            }
        }
    }

    HomeScreen(
        state = homeState,
        onEvent = homeViewModel::onEvent,
        onPhotoClick = onPhotoClick,
        onOpenSettings = onOpenSettings,
        onOpenSearch = onOpenSearch,
        onCreateRoll = onCreateRoll,
        // Dock 已不在首页（D43）：采样源与"画布在动"都由 shell 持有，这里只转发
        glassBackdrop = glassBackdrop,
        canvasInteraction = canvasInteraction,
        snackbarHostState = snackbarHostState,
        assignSheet = assignSheet,
        rollChoices = rollChoices,
        onPickRoll = homeViewModel::assignToRoll,
        onDismissAssignSheet = homeViewModel::dismissAssignSheet,
        onCreateRollForBatch = onCreateRollForBatch,
    )
}

/**
 * 胶卷库路由（D40 建立，D43 改为一级页面）。
 *
 * 与设置页一样是独立 ViewModel：建卷成功后列表靠 Room 的 Flow 自己刷新，
 * 两个页面之间不需要任何"通知刷新"的回调。
 *
 * 没有 `onBack`：它是 tab，不是进栈。D43 之前这里传的是"回首页"，
 * 于是顶栏画了一个返回箭头——点它等于切 tab，语义是错的。
 *
 * ViewModel 挂在 Activity 的 `ViewModelStore` 上，所以进详情再返回时，
 * 用户选中的筛选桶（`selectFilter`）还在原处，不需要 saveable。
 */
@Composable
private fun FilmRollListRoute(
    container: AppContainer,
    onCreateRoll: () -> Unit,
    onOpenRoll: (Long) -> Unit,
    glassBackdrop: HazeState,
) {
    val listViewModel: FilmRollListViewModel = viewModel(
        factory = FilmRollListViewModel.factory(container),
    )
    val listState by listViewModel.uiState.collectAsStateWithLifecycle()

    FilmRollListScreen(
        state = listState,
        onCreateClick = onCreateRoll,
        onOpenRoll = onOpenRoll,
        onRetry = listViewModel::retry,
        onFilterSelect = listViewModel::selectFilter,
        glassBackdrop = glassBackdrop,
    )
}

/**
 * 建卷路由（D40，D42 改为选择驱动）。
 *
 * `leave()` 在两条路径上调用——创建成功与退出页面。它是「本次填表结束」的信号，
 * 少了它，第二次进来会看到上一卷的残留输入（见 [RollCreateViewModel] 的注释）。
 *
 * 创建成功后**进胶卷详情页**：用户刚建完一卷，接下来要看的是这卷本身
 * （还剩多少张没导、装的哪台机器），退回列表只会多一张卡片。
 */
@Composable
private fun RollCreateRoute(
    container: AppContainer,
    pendingAssignPhotoIds: List<Long>,
    onBack: () -> Unit,
    onCreated: (Long, String?) -> Unit,
) {
    val createViewModel: RollCreateViewModel = viewModel(
        factory = RollCreateViewModel.factory(container),
    )
    val form by createViewModel.form.collectAsStateWithLifecycle()
    val isSubmitting by createViewModel.isSubmitting.collectAsStateWithLifecycle()
    val stocks by createViewModel.stocks.collectAsStateWithLifecycle()
    val cameras by createViewModel.cameraDevices.collectAsStateWithLifecycle()
    // 库存剩余量（D55）：只用于在选择器里显示「剩 N 卷」，不参与建卷校验
    val remainingByKey by createViewModel.inventoryRemaining.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    // 导入后归卷（D56）：进页时把这批照片交给 ViewModel，建完自动落位。
    // 一次性读取（rememberSnapshotStateFlow 的当前值），重建不会重复赋值。
    LaunchedEffect(pendingAssignPhotoIds) {
        createViewModel.setPendingAssign(pendingAssignPhotoIds)
    }

    LaunchedEffect(createViewModel, resources) {
        createViewModel.effects.collect { effect ->
            when (effect) {
                is RollCreateEffect.Created -> {
                    createViewModel.leave()
                    // 归卷结果翻成一句提示带到详情页（D56）：成功也要说，
                    // "建完直接进详情、自己数格子"不算反馈
                    onCreated(effect.rollId, effect.assignResult?.let { result ->
                        resources.getString(result.messageRes(), *result.messageArgs().toTypedArray())
                    })
                }

                // 校验失败留在页面上：用户要改的正是这里的内容
                is RollCreateEffect.Invalid -> {
                    val args = effect.error.messageArgs()
                    snackbarHostState.showSnackbar(
                        resources.getString(
                            effect.error.messageRes(),
                            *args.toTypedArray(),
                        ),
                    )
                }

                // 型号冲突带上库里现值，否则用户不知道该改 ISO 还是改型号名
                is RollCreateEffect.StockConflict -> snackbarHostState.showSnackbar(
                    resources.getString(
                        R.string.roll_error_stock_conflict,
                        effect.modelName,
                        effect.existingIso,
                        effect.existingFormat,
                    ),
                )

                RollCreateEffect.Failed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.roll_create_failed))
            }
        }
    }

    RollCreateScreen(
        form = form,
        stocks = stocks,
        cameras = cameras,
        remainingByKey = remainingByKey,
        isSubmitting = isSubmitting,
        onBack = {
            createViewModel.leave()
            onBack()
        },
        onStockSelected = createViewModel::onStockSelected,
        onCameraSelected = createViewModel::onCameraSelected,
        onCameraAdded = createViewModel::addCamera,
        onLoadedAtChange = createViewModel::onLoadedAtChange,
        onDevelopedAtChange = createViewModel::onDevelopedAtChange,
        onFramesStep = createViewModel::onFramesStep,
        onNoteChange = createViewModel::onNoteChange,
        onSubmit = createViewModel::submit,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * 胶卷详情路由（D42）。
 *
 * 与照片详情同一个模式：单实例 + `open(rollId)`，不为每一卷各留一个 ViewModel。
 */
@Composable
private fun FilmRollDetailRoute(
    container: AppContainer,
    rollId: Long,
    flashMessage: String?,
    onFlashShown: () -> Unit,
    onBack: () -> Unit,
    onOpenPhoto: (Long) -> Unit,
) {
    val detailViewModel: FilmRollDetailViewModel = viewModel(
        factory = FilmRollDetailViewModel.factory(container),
    )
    LaunchedEffect(rollId) { detailViewModel.open(rollId) }
    val state by detailViewModel.uiState.collectAsStateWithLifecycle()
    val picker by detailViewModel.picker.collectAsStateWithLifecycle()
    val advanceDialog by detailViewModel.advanceDialog.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    // 建卷带过来的一次性提示（D56 归卷结果）。显示完就清掉：
    // 留在状态里会在下一次进详情页时再弹一遍。
    LaunchedEffect(flashMessage) {
        if (flashMessage != null) {
            snackbarHostState.showSnackbar(flashMessage)
            onFlashShown()
        }
    }

    LaunchedEffect(detailViewModel) {
        detailViewModel.effects.collect { result ->
            // 只有失败会走到这里（D58：成功不再发副作用，帧号前进本身就是反馈）。
            // Attached 分支仅为 sealed when 穷尽而保留，实际不会收到。
            // 每一种失败都要说清"下一步能做什么"。这里统一只说事实与出路，
            // 不写"出错了"——用户从"这一帧刚有照片了"能立刻知道该换一格
            snackbarHostState.showSnackbar(
                when (result) {
                    is FrameAttachResult.Attached ->
                        resources.getString(R.string.roll_frame_attach_success, result.frameNo)

                    FrameAttachResult.FrameMissing ->
                        resources.getString(R.string.roll_frame_attach_frame_missing)

                    FrameAttachResult.FrameOccupied ->
                        resources.getString(R.string.roll_frame_attach_occupied)

                    FrameAttachResult.PhotoMissing ->
                        resources.getString(R.string.roll_frame_attach_photo_missing)

                    FrameAttachResult.Failed ->
                        resources.getString(R.string.roll_frame_attach_failed)
                },
            )
        }
    }

    // 状态流转的结果（D47）：成功要报「变成了哪一步」，失败要说清是日期不对
    // 还是状态刚被别人改过——后者不是错误，是"再看一眼"。
    LaunchedEffect(detailViewModel) {
        detailViewModel.advanceEffects.collect { result ->
            snackbarHostState.showSnackbar(
                when (result) {
                    is RollAdvanceResult.Advanced -> resources.getString(
                        R.string.roll_advance_done,
                        resources.getString(result.to.labelRes()),
                    )

                    RollAdvanceResult.RollMissing ->
                        resources.getString(R.string.roll_advance_missing)

                    RollAdvanceResult.StatusChanged ->
                        resources.getString(R.string.roll_advance_changed)

                    is RollAdvanceResult.Rejected ->
                        resources.getString(result.reason.rejectMessageRes())

                    RollAdvanceResult.Failed ->
                        resources.getString(R.string.roll_advance_failed)
                },
            )
        }
    }

    FilmRollDetailScreen(
        state = state,
        onBack = onBack,
        picker = picker,
        onOpenFrame = detailViewModel::openPicker,
        onOpenPhoto = onOpenPhoto,
        onDismissPicker = detailViewModel::closePicker,
        onPickPhoto = detailViewModel::attach,
        advanceDialog = advanceDialog,
        onRequestAdvance = detailViewModel::requestAdvance,
        onDismissAdvance = detailViewModel::dismissAdvance,
        onConfirmAdvance = detailViewModel::confirmAdvance,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * 设备库路由（D51）。
 *
 * 归档操作在这里发起、结果也在这里提示：列表页需要一个"归档"入口，
 * 但它藏在编辑页底部，所以两页共用一个结果通道最省事——`snackbarHostState`
 * 由 shell 层持有会更好，但当前只有这一条链需要，就地持有即可。
 */
@Composable
private fun DeviceListRoute(
    container: AppContainer,
    onCreate: () -> Unit,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
    glassBackdrop: HazeState,
) {
    val listViewModel: DeviceListViewModel = viewModel(
        factory = DeviceListViewModel.factory(container),
    )
    val state by listViewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)

    DeviceListScreen(
        state = state,
        onCreateClick = onCreate,
        onOpenDevice = { device -> onOpen(device.id) },
        onRetry = { /* 设备列表由 Flow 驱动，重进页面即重订阅 */ },
        glassBackdrop = glassBackdrop,
    )
}

/**
 * 库存路由（D55/D56）。
 *
 * 保存结果走 Snackbar：入库/校正都是一次性反馈，不进状态（旋屏不该重播）。
 */
@Composable
private fun InventoryRoute(
    container: AppContainer,
    onBack: () -> Unit,
    glassBackdrop: HazeState,
) {
    val inventoryViewModel: InventoryViewModel = viewModel(
        factory = InventoryViewModel.factory(container),
    )
    val rows by inventoryViewModel.rows.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(inventoryViewModel, resources) {
        inventoryViewModel.effects.collect { effect ->
            snackbarHostState.showSnackbar(resources.getString(effect.messageRes()))
        }
    }

    InventoryScreen(
        rows = rows,
        onBack = onBack,
        onPurchase = { row, quantity -> inventoryViewModel.purchase(row.option, quantity) },
        onCorrect = { row, quantity ->
            row.stockId?.let { id -> inventoryViewModel.correct(id, quantity) }
        },
        snackbarHostState = snackbarHostState,
        glassBackdrop = glassBackdrop,
    )
}

/**
 * 设备编辑路由（D51）。
 *
 * `openExisting` 需要完整的一台设备，而路由只带 id。所以这里从列表的同一份流里
 * 找那一台——找不到（并发删除）就先不填，让页面停在保存按钮禁用态，
 * 用户按返回即可，不会看到一屏空白表单让人误以为"这是一台新设备"。
 */
@Composable
private fun DeviceEditRoute(
    container: AppContainer,
    deviceId: Long,
    onBack: () -> Unit,
) {
    val editViewModel: DeviceEditViewModel = viewModel(
        factory = DeviceEditViewModel.factory(container),
    )
    val listViewModel: DeviceListViewModel = viewModel(
        factory = DeviceListViewModel.factory(container),
    )
    val editForm by editViewModel.form.collectAsStateWithLifecycle()
    val isSaving by editViewModel.isSaving.collectAsStateWithLifecycle()
    val listState by listViewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    // 归档前二次确认（D51）：归档不可撤销，而它藏在编辑页底部——一个"顺手点到位"的位置。
    // 确认框里必须写清"它被 N 卷用过"，那是用户判断该不该归档的唯一依据
    var pendingArchive by remember { mutableStateOf<com.filmto.app.domain.model.CameraDeviceDetail?>(null) }

    LaunchedEffect(editViewModel, resources) {
        editViewModel.archiveEffects.collect { result ->
            if (result == com.filmto.app.domain.model.DeviceArchiveResult.Archived) {
                editViewModel.leave()
                onBack()
            } else {
                snackbarHostState.showSnackbar(
                    resources.getString(result.messageRes(), editForm.name),
                )
            }
        }
    }

    LaunchedEffect(deviceId, listState) {
        val content = listState as? DeviceListUiState.Content ?: return@LaunchedEffect
        if (deviceId == NO_DEVICE) {
            editViewModel.openNew()
        } else {
            val device = (content.active + content.archived).firstOrNull { it.id == deviceId }
            device?.let(editViewModel::openExisting)
        }
    }

    LaunchedEffect(editViewModel, resources) {
        editViewModel.effects.collect { result ->
            if (result.isSuccess()) {
                editViewModel.leave()
                onBack()
            } else {
                val message = when (result) {
                    is com.filmto.app.domain.model.DeviceSaveResult.NameTaken ->
                        resources.getString(result.messageRes(), result.existingName)

                    else -> resources.getString(result.messageRes())
                }
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        DeviceEditScreen(
            form = editForm,
            isSaving = isSaving,
            onBack = {
                editViewModel.leave()
                onBack()
            },
            onNameChange = editViewModel::onNameChange,
            onTypeChange = editViewModel::onTypeChange,
            onBrandChange = editViewModel::onBrandChange,
            onModelChange = editViewModel::onModelChange,
            onFormatChange = editViewModel::onFormatChange,
            onNoteChange = editViewModel::onNoteChange,
            onSave = editViewModel::save,
            // 归档入口只对"已存在的设备"开放；新增一台还没保存的设备没有可归档的对象
            onArchive = if (deviceId == NO_DEVICE) {
                null
            } else {
                { pendingArchive = formOf(listState, deviceId) }
            },
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp),
        )

        pendingArchive?.let { device ->
            ArchiveConfirmDialog(
                device = device,
                onConfirm = {
                    pendingArchive = null
                    editViewModel.archive()
                },
                onDismiss = { pendingArchive = null },
            )
        }
    }
}

/** 从列表快照里取当前这台设备。取不到（并发删除）时返回 null，确认框就不会弹。 */
private fun formOf(
    state: DeviceListUiState,
    deviceId: Long,
): com.filmto.app.domain.model.CameraDeviceDetail? {
    val content = state as? DeviceListUiState.Content ?: return null
    return (content.active + content.archived).firstOrNull { it.id == deviceId }
}

/**
 * 归档确认框。
 *
 * 文案分两种：被引用过的设备特别说明"不能删除，只能归档"——那是 PRD F3 的硬约束，
 * 用户会问"为什么没有删除"。没被引用过的也说清"归档后可以再改回来"，
 * 否则用户会因为怕丢失而不敢点。
 */
@Composable
private fun ArchiveConfirmDialog(
    device: com.filmto.app.domain.model.CameraDeviceDetail,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.device_archive_confirm_title, device.displayName)) },
        text = {
            Text(
                stringResource(
                    if (device.usedRollCount > 0) {
                        R.string.device_archive_confirm_body_used
                    } else {
                        R.string.device_archive_confirm_body_unused
                    },
                    device.usedRollCount,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.device_archive_confirm_action),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.device_archive_cancel))
            }
        },
    )
}

/**
 * 搜索页路由（D49）。
 *
 * 与设置页一样是独立 ViewModel：搜索页只读，不写库，也不产生任何副作用，
 * 所以不需要 effect 通道，只取两个状态（输入框内容 + 派生结果）。
 */
@Composable
private fun PhotoSearchRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenPhoto: (Long) -> Unit,
) {
    val searchViewModel: PhotoSearchViewModel = viewModel(
        factory = PhotoSearchViewModel.factory(container),
    )
    val query by searchViewModel.query.collectAsStateWithLifecycle()
    val state by searchViewModel.uiState.collectAsStateWithLifecycle()

    // 系统返回键与左上角箭头同一个动作：搜索页没有"部分退出的子状态"
    BackHandler(onBack = onBack)

    PhotoSearchScreen(
        query = query,
        state = state,
        onQueryChange = searchViewModel::onQueryChange,
        onSubmit = searchViewModel::submit,
        onClear = searchViewModel::clear,
        onOpenPhoto = onOpenPhoto,
        onBack = onBack,
    )
}

/**
 * 设置页路由。
 *
 * 单独一个 ViewModel 而不是复用 HomeViewModel：设置页改完值之后，
 * 首页靠 DataStore 的 Flow 自己收到变化，两个页面之间不需要任何直接通信。
 * 这也是为什么设置页返回时不需要「通知首页刷新」这类回调。
 */
@Composable
private fun SettingsRoute(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.factory(container),
    )
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    SettingsScreen(
        state = settingsState,
        onSelectLayoutMode = settingsViewModel::selectLayoutMode,
        onBack = onBack,
    )
}

@Composable
private fun PhotoDetailRoute(
    container: AppContainer,
    photoId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenPhoto: (Long) -> Unit,
) {
    // 单实例 + open(photoId)：不要给每张照片一个独立 key。`viewModel(key = ...)` 创建的实例
    // 会一直留在 Activity 的 ViewModelStore 里，看过的每张照片都会留下一条 Room 观察（D21）
    val detailViewModel: PhotoDetailViewModel = viewModel(factory = PhotoDetailViewModel.factory(container))
    val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()
    val isDeleting by detailViewModel.isDeleting.collectAsStateWithLifecycle()
    // 同卷帧条（D61）：单独一条流，切照片时保留上一次的卷数据
    val filmstrip by detailViewModel.filmstrip.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    // 同一详情会话内换照片（帧条）保留当前 Content；新会话从 Loading 开始。
    // 会话切换时 SaveableStateProvider 的 key 会变，本 composable 随之重建，
    // lastOpenedPhotoId 回到 NO_PHOTO，因此这里天然区分"会话切换"与"帧条切换"。
    var lastOpenedPhotoId by remember { mutableLongStateOf(NO_PHOTO) }
    LaunchedEffect(photoId) {
        val keepContent = lastOpenedPhotoId != NO_PHOTO
        detailViewModel.open(photoId, keepContent = keepContent)
        lastOpenedPhotoId = photoId
    }

    // 删除结果是"发生即过去"的事件，走 effect 通道而不是 UiState：
    // 放进状态会在旋屏重建时重放成"又返回一次"或"又弹一次失败提示"
    LaunchedEffect(detailViewModel, resources) {
        detailViewModel.effects.collect { effect ->
            when (effect) {
                // 成功：回到首页。照片墙由 Room 的 Flow 自己更新，不需要额外通知
                PhotoDetailEffect.Deleted -> onBack()

                PhotoDetailEffect.DeleteFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.detail_delete_failed))

                // 档案已删、文件没删：此时页面已落到「照片已不存在」，
                // 正好在这里说明还剩一个文件需要手动清理，所以不返回
                PhotoDetailEffect.FileCleanupFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.detail_delete_file_failed))
            }
        }
    }

    PhotoDetailScreen(
        state = detailState,
        onBack = onBack,
        onRetry = detailViewModel::onRetry,
        onDelete = detailViewModel::deletePhoto,
        onEdit = onEdit,
        isDeleting = isDeleting,
        snackbarHostState = snackbarHostState,
        filmstrip = filmstrip,
        onOpenPhoto = onOpenPhoto,
    )
}

/**
 * 编辑页路由。
 *
 * 与详情页一样是单实例 + `open(photoId)`：`viewModel(key = ...)` 会为每张照片
 * 留下一个实例和一条 Room 观察，浏览几十张后就变成实打实的泄漏（D21）。
 *
 * `leave()` 在两处调用——保存成功与退出页面。它是「本次编辑会话结束」的信号，
 * 少了它，下次进来会看到上次的残留表单（见 [PhotoEditViewModel] 的注释）。
 */
@Composable
private fun PhotoEditRoute(
    container: AppContainer,
    photoId: Long,
    onBack: () -> Unit,
) {
    val editViewModel: PhotoEditViewModel = viewModel(factory = PhotoEditViewModel.factory(container))
    val editState by editViewModel.uiState.collectAsStateWithLifecycle()
    val editOptions by editViewModel.options.collectAsStateWithLifecycle()
    val isSaving by editViewModel.isSaving.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(photoId) { editViewModel.open(photoId) }

    LaunchedEffect(editViewModel, resources) {
        editViewModel.effects.collect { effect ->
            when (effect) {
                // 保存成功直接退回详情页：那边由 Room 的 Flow 自己刷新，不需要额外通知。
                // 不在这里弹「已保存」——Snackbar 会跟着当前页面一起消失，等于没弹
                PhotoEditEffect.Saved -> {
                    editViewModel.leave()
                    onBack()
                }

                // 记录在编辑期间被删掉：留在这个页面上没有可保存的对象，只能返回
                PhotoEditEffect.PhotoGone -> {
                    editViewModel.leave()
                    onBack()
                }

                is PhotoEditEffect.Invalid -> {
                    val arg = effect.error.messageArg()
                    val message = if (arg != null) {
                        resources.getString(effect.error.messageRes(), arg)
                    } else {
                        resources.getString(effect.error.messageRes())
                    }
                    snackbarHostState.showSnackbar(message)
                }

                PhotoEditEffect.SaveFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.edit_save_failed))
            }
        }
    }

    PhotoEditScreen(
        state = editState,
        options = editOptions,
        onBack = {
            editViewModel.leave()
            onBack()
        },
        onTitleChange = editViewModel::onTitleChange,
        onNoteChange = editViewModel::onNoteChange,
        onLocationChange = editViewModel::onLocationChange,
        onShotAtChange = editViewModel::onShotAtChange,
        onDevelopedAtChange = editViewModel::onDevelopedAtChange,
        onRollSelect = editViewModel::onRollSelected,
        onFrameSelect = editViewModel::onFrameSelected,
        onSave = editViewModel::save,
        onRetry = editViewModel::retry,
        isSaving = isSaving,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * 从 Application 取依赖容器。
 *
 * 这是唯一允许的"取容器"入口：Activity 不传容器给 Composable，
 * 避免同一个 Composable 在不同宿主下拿到不同实例。
 */
@Composable
private fun rememberContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) {
        (context.applicationContext as FilmtoApplication).container
    }
}

/** 可保存状态的 key。只是标识，不参与路由匹配（本应用没有深链）。 */
private const val ROUTE_HOME = "home"
private const val ROUTE_ALBUM = "album"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_SEARCH = "search"
private const val ROUTE_MORE = "more"
private const val ROUTE_DEVICES = "devices"
private const val ROUTE_INVENTORY = "inventory"
private const val ROUTE_DEVICE_EDIT = "device-edit-"

/** 设备编辑页的"新增"哨兵值。用 -1 而不是 0：0 也是合法主键的边界值，容易看错。 */
private const val NO_DEVICE = -1L
private const val NO_PHOTO = -1L
private const val ROUTE_PHOTO_DETAIL = "photo-detail-"
private const val ROUTE_PHOTO_EDIT = "photo-edit-"
private const val ROUTE_FILM = "film"
private const val ROUTE_ROLL_CREATE = "roll-create"
private const val ROUTE_ROLL_DETAIL = "roll-detail-"
