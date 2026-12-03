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
import com.filmto.app.feature.detail.PhotoDetailScreen
import com.filmto.app.feature.detail.PhotoDetailViewModel
import com.filmto.app.feature.home.HomeEffect
import com.filmto.app.feature.home.HomeScreen
import com.filmto.app.feature.home.HomeViewModel

/**
 * 应用根 Composable：负责「取容器 → 取 ViewModel → 收集状态与副作用 → 下发事件」。
 *
 * **路由方式（D21）**：用一个 `rememberSaveable` 的单槽状态表达「首页 / 照片详情」，
 * 不引入 navigation-compose。理由：只有两级、只有一个参数（photoId），
 * navigation 的收益（深链、多返回栈、参数序列化）现在都用不上，而代价是新增依赖、
 * 一组必须遵守的 route 字符串约定，以及一套需要学习的状态机。等第三个页面出现再引，
 * 届时本文件就是集中声明路由表的地方（ARCHITECTURE R6）。
 *
 * `saveableStateHolder` 不是可选项：详情页返回后，首页的滚动位置必须还在原位。
 * 直接靠 if/else 切换，HomeScreen 会离开组合、`rememberSaveable` 的滚动状态被丢弃，
 * 用户点开第 30 张照片再返回就被弹回顶部。
 */
@Composable
fun FilmtoApp() {
    val container = rememberContainer()
    val stateHolder = rememberSaveableStateHolder()
    var openedPhotoId by rememberSaveable { mutableStateOf<Long?>(null) }

    val photoId = openedPhotoId
    if (photoId == null) {
        stateHolder.SaveableStateProvider(key = ROUTE_HOME) {
            HomeRoute(
                container = container,
                onPhotoClick = { clickedId -> openedPhotoId = clickedId },
            )
        }
    } else {
        stateHolder.SaveableStateProvider(key = "$ROUTE_PHOTO_DETAIL$photoId") {
            PhotoDetailRoute(
                container = container,
                photoId = photoId,
                onBack = { openedPhotoId = null },
            )
        }
    }
}

@Composable
private fun HomeRoute(
    container: AppContainer,
    onPhotoClick: (Long) -> Unit,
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
        snackbarHostState = snackbarHostState,
    )
}

@Composable
private fun PhotoDetailRoute(
    container: AppContainer,
    photoId: Long,
    onBack: () -> Unit,
) {
    // 单实例 + open(photoId)：不要给每张照片一个独立 key。`viewModel(key = ...)` 创建的实例
    // 会一直留在 Activity 的 ViewModelStore 里，看过的每张照片都会留下一条 Room 观察（D21）
    val detailViewModel: PhotoDetailViewModel = viewModel(factory = PhotoDetailViewModel.factory(container))
    val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(photoId) { detailViewModel.open(photoId) }

    PhotoDetailScreen(
        state = detailState,
        onBack = onBack,
        onRetry = detailViewModel::onRetry,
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
private const val ROUTE_PHOTO_DETAIL = "photo-detail-"
