package com.filmto.app.core.ui.component

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filmto.app.core.ui.navigation.AppTab
import com.filmto.app.core.ui.theme.FilmtoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Dock 的入口清单与顺序（D60）。
 *
 * [DockRoutesTest] 只能证明路由判定把 `album` 当一级，
 * 证明不了**Dock 真的画了四格、且顺序是主人指定的首页｜影集｜胶卷｜更多**。
 * 顺序写错的表现是「点影集，胶囊滑到胶卷那格」——只有界面测试抓得住。
 *
 * [DockRoutesTest]: com.filmto.app.core.ui.navigation.DockRoutesTest
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class DockTabsTest {

    @get:Rule
    val compose = createComposeRule()

    private val labels = listOf("首页", "影集", "胶卷", "更多")

    @Test
    fun `四个入口按首页影集胶卷更多的顺序渲染`() {
        compose.setContent {
            FilmtoTheme {
                FilmtoDock(selected = AppTab.HOME, onSelect = {})
            }
        }

        val xs = labels.map { label ->
            compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.left
        }

        assertTrue(
            "入口顺序错了吗：$labels 的横坐标是 $xs",
            xs.zipWithNext().all { (a, b) -> a < b },
        )
    }

    @Test
    fun `点影集把 ALBUM 交给外层导航`() {
        val picked = mutableListOf<AppTab>()
        compose.setContent {
            FilmtoTheme {
                FilmtoDock(selected = AppTab.HOME, onSelect = { picked += it })
            }
        }

        compose.onNodeWithText("影集").performClick()

        assertEquals(listOf(AppTab.ALBUM), picked)
    }
}
