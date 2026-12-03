package com.filmto.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
        // 界面固定浅色（D01），系统栏图标必须固定为深色。
        // 若沿用默认的 auto 策略，系统处于深色模式时会给出浅色图标，在 #FAFAFA 上不可见。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        setContent {
            FilmtoTheme {
                FilmtoApp()
            }
        }
    }
}
