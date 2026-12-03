package com.filmto.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.filmto.app.core.ui.theme.FilmtoTheme

/**
 * 唯一 Activity（单 Activity + Compose 架构）。
 *
 * 职责边界：窗口配置与根 Composable 挂载，不放业务逻辑、不直接持有数据源。
 * 新增页面一律以 Composable 形式加入 FilmtoApp 的路由表，禁止新建 Activity。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            FilmtoTheme {
                FilmtoApp()
            }
        }
    }
}
