package com.filmto.app

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.filmto.app.core.di.AppContainer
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
import com.filmto.app.feature.film.messageRes
import com.filmto.app.feature.home.HomeEffect
import com.filmto.app.feature.home.HomeScreen
import com.filmto.app.feature.home.HomeViewModel
import com.filmto.app.feature.settings.SettingsScreen
import com.filmto.app.feature.settings.SettingsViewModel

/**
 * 应用根 Composable：负责「取容器 → 取 ViewModel → 收集状态与副作用 → 下发事件」。
 *
 * **路由方式（D21）**：用一个 `rememberSaveable` 的字符串路由 + 一个照片 id，
 * 不引入 navigation-compose。D21 原本约定「等第三个页面出现再引」，
 * 现在设置页出现了，但结论没有变：三个页面全是平级、只有一个可选参数（photoId）、
 * 没有深链也没有多返回栈。引 navigation 要换来一整套 route 字符串约定、
 * 参数序列化和需要学习的状态机，而收益仍然是零。
 *
 * 真正该引的时机是「需要深链（通知点开某张照片）或返回栈超过一层」，
 * 到那时本文件就是集中声明路由表的地方（ARCHITECTURE R6）。
 *
 * `saveableStateHolder` 不是可选项：详情页返回后，首页的滚动位置与
 * 无界画布的世界坐标必须还在原位。直接 if/else 切换会让首页离开组合、
 * 状态被丢弃，用户点开第 30 张照片再返回就被弹回顶部。
 */
@Composable
fun FilmtoApp() {
    val container = rememberContainer()
    val stateHolder = rememberSaveableStateHolder()
    var route by rememberSaveable { mutableStateOf(ROUTE_HOME) }
    var openedPhotoId by rememberSaveable { mutableStateOf(-1L) }
    var openedRollId by rememberSaveable { mutableStateOf(-1L) }
    // 建卷页从哪来（列表 / 首页）。路由是单层的，返回目标只能靠这个记住——
    // 否则从首页进去建卷，退回时会落在胶卷列表，用户会以为自己走错了页面
    var rollCreateOrigin by rememberSaveable { mutableStateOf(ROUTE_HOME) }

    when (route) {
        ROUTE_PHOTO_DETAIL -> stateHolder.SaveableStateProvider(key = "$ROUTE_PHOTO_DETAIL$openedPhotoId") {
            PhotoDetailRoute(
                container = container,
                photoId = openedPhotoId,
                onBack = { route = ROUTE_HOME },
                onEdit = { route = ROUTE_PHOTO_EDIT },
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

        ROUTE_SETTINGS -> stateHolder.SaveableStateProvider(key = ROUTE_SETTINGS) {
            SettingsRoute(
                container = container,
                onBack = { route = ROUTE_HOME },
            )
        }

        ROUTE_FILM -> stateHolder.SaveableStateProvider(key = ROUTE_FILM) {
            FilmRollListRoute(
                container = container,
                onBack = { route = ROUTE_HOME },
                onCreateRoll = {
                    rollCreateOrigin = ROUTE_FILM
                    route = ROUTE_ROLL_CREATE
                },
                onOpenRoll = { rollId ->
                    openedRollId = rollId
                    route = ROUTE_ROLL_DETAIL
                },
            )
        }

        // 建卷页的返回目标是胶卷列表，不是首页：用户从列表进来，退出就该回到列表
        ROUTE_ROLL_CREATE -> stateHolder.SaveableStateProvider(key = ROUTE_ROLL_CREATE) {
            RollCreateRoute(
                container = container,
                onBack = { route = rollCreateOrigin },
                // 创建成功进详情页（D42）：用户刚建完一卷，下一步就是看这卷或往里导照片。
                // 退回列表也说得通，但那一屏只多了一张卡片，等于什么都没发生。
                onCreated = { rollId ->
                    openedRollId = rollId
                    route = ROUTE_ROLL_DETAIL
                },
            )
        }

        // 详情只能从列表或建卷页进入，两条路的返回都是列表
        ROUTE_ROLL_DETAIL -> stateHolder.SaveableStateProvider(key = "$ROUTE_ROLL_DETAIL$openedRollId") {
            FilmRollDetailRoute(
                container = container,
                rollId = openedRollId,
                onBack = { route = ROUTE_FILM },
            )
        }

        else -> stateHolder.SaveableStateProvider(key = ROUTE_HOME) {
            HomeRoute(
                container = container,
                onPhotoClick = { clickedId ->
                    openedPhotoId = clickedId
                    route = ROUTE_PHOTO_DETAIL
                },
                onOpenSettings = { route = ROUTE_SETTINGS },
                onOpenFilm = { route = ROUTE_FILM },
                onCreateRoll = {
                    rollCreateOrigin = ROUTE_HOME
                    route = ROUTE_ROLL_CREATE
                },
            )
        }
    }
}

@Composable
private fun HomeRoute(
    container: AppContainer,
    onPhotoClick: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFilm: () -> Unit,
    onCreateRoll: () -> Unit,
) {
    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(container))
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()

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
            }
        }
    }

    HomeScreen(
        state = homeState,
        onEvent = homeViewModel::onEvent,
        onPhotoClick = onPhotoClick,
        onOpenSettings = onOpenSettings,
        onOpenFilm = onOpenFilm,
        onCreateRoll = onCreateRoll,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * 胶卷列表路由（D40）。
 *
 * 与设置页一样是独立 ViewModel：建卷成功后列表靠 Room 的 Flow 自己刷新，
 * 两个页面之间不需要任何"通知刷新"的回调。
 */
@Composable
private fun FilmRollListRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onCreateRoll: () -> Unit,
    onOpenRoll: (Long) -> Unit,
) {
    val listViewModel: FilmRollListViewModel = viewModel(
        factory = FilmRollListViewModel.factory(container),
    )
    val listState by listViewModel.uiState.collectAsStateWithLifecycle()

    FilmRollListScreen(
        state = listState,
        onBack = onBack,
        onCreateClick = onCreateRoll,
        onOpenRoll = onOpenRoll,
        onRetry = listViewModel::retry,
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
    onBack: () -> Unit,
    onCreated: (Long) -> Unit,
) {
    val createViewModel: RollCreateViewModel = viewModel(
        factory = RollCreateViewModel.factory(container),
    )
    val form by createViewModel.form.collectAsStateWithLifecycle()
    val isSubmitting by createViewModel.isSubmitting.collectAsStateWithLifecycle()
    val stocks by createViewModel.stocks.collectAsStateWithLifecycle()
    val cameras by createViewModel.cameraDevices.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(createViewModel, resources) {
        createViewModel.effects.collect { effect ->
            when (effect) {
                is RollCreateEffect.Created -> {
                    createViewModel.leave()
                    onCreated(effect.rollId)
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
    onBack: () -> Unit,
) {
    val detailViewModel: FilmRollDetailViewModel = viewModel(
        factory = FilmRollDetailViewModel.factory(container),
    )
    LaunchedEffect(rollId) { detailViewModel.open(rollId) }
    val state by detailViewModel.uiState.collectAsStateWithLifecycle()

    FilmRollDetailScreen(
        state = state,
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
) {
    // 单实例 + open(photoId)：不要给每张照片一个独立 key。`viewModel(key = ...)` 创建的实例
    // 会一直留在 Activity 的 ViewModelStore 里，看过的每张照片都会留下一条 Room 观察（D21）
    val detailViewModel: PhotoDetailViewModel = viewModel(factory = PhotoDetailViewModel.factory(container))
    val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()
    val isDeleting by detailViewModel.isDeleting.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(photoId) { detailViewModel.open(photoId) }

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
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_PHOTO_DETAIL = "photo-detail-"
private const val ROUTE_PHOTO_EDIT = "photo-edit-"
private const val ROUTE_FILM = "film"
private const val ROUTE_ROLL_CREATE = "roll-create"
private const val ROUTE_ROLL_DETAIL = "roll-detail-"
