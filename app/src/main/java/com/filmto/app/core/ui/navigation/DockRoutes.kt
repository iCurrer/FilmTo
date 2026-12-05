package com.filmto.app.core.ui.navigation

/**
 * Dock 显示与否的判定（D52）。
 *
 * ## 为什么单独抽出来
 *
 * 原来这段判定是 `FilmtoApp` 里的一串 `||`。它有一个特点：**写错只会被真机发现**——
 *
 * - 漏加一个二级路由 → 那个二级页面上多出一条 Dock，底部内容被压住；
 * - 漏加一个一级路由 → 那个一级页面没有 Dock，用户以为导航坏了；
 * - 把二级路由写成前缀匹配（`"device-edit-"` 是带 id 的 key）→ 判定永远不会命中。
 *
 * 三种都会「看起来像渲染 bug」，而它们其实是纯逻辑。抽成纯函数之后，
 * `DockRoutesTest` 可以用一条用例钉住「所有一级路由都在、所有二级路由都不在」。
 *
 * ## 为什么是"枚举二级"而不是"枚举一级"
 *
 * 漏一个二级 = 多一条 Dock（看得见、可修）；漏一个一级 = 页面没有导航（用户以为坏了）。
 * 两种都不好，但前者的代价小得多。这条取舍保留原样，只是把位置从 shell 挪到这里，
 * 并加了测试兜住。
 */
object DockRoutes {

    /** 二级页面：有返回箭头、**没有 Dock**。 */
    private val secondaryPrefixes = listOf(
        "photo-detail-",
        "photo-edit-",
        "device-edit-",
        // 胶卷详情的 key 是 `roll-detail-<id>`（带 id），所以它既要出现在精确集合里
        // （裸的 `roll-detail` 也合法），也要在这里——否则 `roll-detail-9` 会掉进
        // "当成一级"的默认分支，详情页上多出一条 Dock
        "roll-detail-",
    )

    /**
     * 二级页面：不带 id 的固定路由。
     *
     * `roll-detail` 与 `devices` 都是**一级页面的子页或本身就属于一级之下的浏览页**：
     * 胶卷详情从胶卷库进、设备库从「更多」进，两者都没有"自己是 tab"的语义。
     */
    private val secondaryExact = setOf(
        "settings",
        "search",
        "roll-create",
        "roll-detail",
        "devices",
        "inventory",
    )

    /** 一级页面：有 Dock、没有返回箭头。 */
    private val topLevel = setOf(
        "home",
        // D60：影集升为一级目的地（空壳页，先不做功能）
        "album",
        "film",
        "more",
    )

    /**
     * 这个路由是不是二级页面。
     *
     * 前缀匹配只对**带 id 的 key** 生效（`photo-detail-42`）。`roll-detail` 这类不带 id 的
     * 路由要单独列：如果为了省事把 `"roll-detail"` 也写成前缀，它就会把未来的
     * `roll-detail-xxx` 一起吃掉——那种"顺手多匹配"比漏匹配更难查。
     */
    fun isSecondary(route: String): Boolean =
        secondaryExact.contains(route) || secondaryPrefixes.any { route.startsWith(it) }

    /** 这个路由是不是一级页面。仅供测试与"两个集合不能重叠"这条不变量使用。 */
    fun isTopLevel(route: String): Boolean = topLevel.contains(route)

    /** 一级路由的全部取值。测试用它证明"每一个都被渲染成一级"。 */
    fun topLevelRoutes(): Set<String> = topLevel
}
