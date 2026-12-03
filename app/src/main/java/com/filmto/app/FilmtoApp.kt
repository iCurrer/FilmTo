package com.filmto.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.filmto.app.feature.gallery.GalleryScreen
import com.filmto.app.feature.gallery.GalleryViewModel

/**
 * 应用根 Composable：负责「取 ViewModel → 收集状态 → 下发事件」。
 *
 * 当前仅一个页面，因此不引入 Navigation 依赖；页面数量超过两个时再引入
 * navigation-compose，并在本文件集中声明路由表，禁止在页面内部各自发起跳转。
 */
@Composable
fun FilmtoApp() {
    val galleryViewModel: GalleryViewModel = viewModel()
    val galleryState by galleryViewModel.uiState.collectAsStateWithLifecycle()

    GalleryScreen(
        state = galleryState,
        onEvent = galleryViewModel::onEvent,
    )
}
