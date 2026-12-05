package com.filmto.app.core.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dock 显示判定（D52）。
 *
 * ## 为什么这个纯逻辑值得单测
 *
 * 它写错只有三种表现，**三种都像"渲染 bug"**：
 *
 * | 写错方式 | 用户看到 | 容易误判为 |
 * | --- | --- | --- |
 * | 漏一个二级路由 | 那个二级页面上多出一条 Dock，底部内容被压住 | 布局问题 |
 * | 漏一个一级路由 | 那个一级页面没有 Dock | 导航坏了 |
 * | 把带 id 的 key 写成精确匹配 | 判定永远不命中 | 条件写错 |
 *
 * 而它本来就是一个字符串集合判断——抽成 [DockRoutes] 之后可以用三条用例钉死，
 * 不需要真机、不需要截图。
 */
class DockRoutesTest {

    @Test
    fun `四个一级路由都有 Dock`() {
        // 漏一个的表现是"这个页面没有底部导航"，用户会以为应用坏了
        // D60：影集升为一级，顺序为首页/影集/胶卷/更多
        listOf("home", "album", "film", "more").forEach { route ->
            assertFalse("一级路由 $route 被误判成二级，会少一条 Dock", DockRoutes.isSecondary(route))
            assertTrue("$route 应在一级集合里", DockRoutes.isTopLevel(route))
        }
    }

    @Test
    fun `一级集合恰好是四个目的地不能多也不能少`() {
        // 多一个意味着 Dock 上出现点了没反应的格；少一个意味着那个页面没有导航
        assertEquals(
            setOf("home", "album", "film", "more"),
            DockRoutes.topLevelRoutes(),
        )
    }

    @Test
    fun `带 id 的二级路由按前缀命中`() {
        // 这类 key 是 `前缀 + id`，写成精确匹配就永远不命中（多出一条 Dock）
        listOf(
            "photo-detail-42",
            "photo-edit-42",
            "device-edit-7",
        ).forEach { route ->
            assertTrue("$route 应是二级", DockRoutes.isSecondary(route))
        }
    }

    @Test
    fun `不带 id 的二级路由按精确命中`() {
        listOf(
            "settings",
            "search",
            "roll-create",
            "roll-detail",
            "devices",
            "inventory",
        ).forEach { route ->
            assertTrue("$route 应是二级", DockRoutes.isSecondary(route))
        }
    }

    @Test
    fun `一级与二级两个集合不重叠`() {
        // 重叠意味着同一个路由既是 tab 又是详情页，那种路由在 shell 里无法被正确渲染
        DockRoutes.topLevelRoutes().forEach { route ->
            assertFalse("$route 同时落在两个集合里", DockRoutes.isSecondary(route))
        }
    }

    @Test
    fun `每个带 id 的 key 都必须是二级`() {
        // 这条用例是 D52 审计出来的真实缺陷的回归测试：
        // `roll-detail-<id>` 以前没进前缀集合，于是**胶卷详情页多出一条 Dock**，
        // 详情页底部被压住——而它在真机上表现为"布局错位"，很难想到是路由判定
        val idKeys = listOf(
            "photo-detail-1",
            "photo-edit-1",
            "device-edit-1",
            "roll-detail-1",
        )
        idKeys.forEach { key ->
            assertTrue("$key 多出一条 Dock：前缀集合漏了它", DockRoutes.isSecondary(key))
        }
    }

    @Test
    fun `未知路由不被当成二级`() {
        // 默认走向"当一级处理"是刻意的取舍：漏一个二级只是多一条 Dock（看得见、可修），
        // 漏一个一级是页面没有导航（用户以为坏了）
        assertFalse(DockRoutes.isSecondary("something-new"))
        assertFalse(DockRoutes.isSecondary(""))
    }

    @Test
    fun `前缀只吃自己有 id 的那一族`() {
        // 带 id 的前缀必须命中；而不带 id 的 `roll-detail` 单独列而不是写成前缀，
        // 是为了不让它顺手把 `roll-detail-xxx` 之外的路由也吃掉
        assertTrue("roll-detail-9 是二级", DockRoutes.isSecondary("roll-detail-9"))
        assertTrue("roll-detail 本身也是二级", DockRoutes.isSecondary("roll-detail"))
        // 一级不能被任何前缀吃掉
        assertFalse(DockRoutes.isSecondary("film"))
        assertFalse(DockRoutes.isSecondary("home"))
    }
}
