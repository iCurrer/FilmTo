package com.filmto.app

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.filmto.app.core.di.AppContainer
import com.filmto.app.feature.home.HomeEffect
import com.filmto.app.feature.home.HomeScreen
import com.filmto.app.feature.home.HomeViewModel

/**
 * 应用根 Composable：负责「取容器 → 取 ViewModel → 收集状态与副作用 → 下发事件」。
 *
 * 当前仅一个页面，因此不引入 Navigation 依赖；页面数量超过两个时再引入
 * navigation-compose，并在本文件集中声明路由表（ARCHITECTURE R6）。
 */
@Composable
fun FilmtoApp() {
    val container = rememberContainer()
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
