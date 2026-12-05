package com.filmto.app.core.ui.navigation

/**
 * 底部 Dock 的一级目的地（D17 建立，D43 上移到 core，D60 扩到四个）。
 *
 * ## 为什么从 `feature/home` 搬出来
 *
 * D17 时只有首页用到它，注释里写着「等胶卷页落地、Dock 被多个页面复用时再上移」。
 * 现在胶卷库是一级目的地、Dock 由 `FilmtoApp` 的 shell 统一渲染（不归任何一个页面），
 * 让胶卷页反向 import `feature.home` 是本末倒置。
 *
 * 语义也变了：它不再是「首页底部导航的选项」，而是**整个应用的导航层级**。
 * 一级目的地 = 有 Dock 的页面（首页 / 影集 / 胶卷库 / 更多）；
 * 二级页面（详情 / 新建 / 编辑 / 设置）没有 Dock。
 *
 * ## 顺序即视觉顺序
 *
 * 声明顺序与 [com.filmto.app.core.ui.component.FilmtoDock] 的 `dockEntries` 必须一致：
 * 胶囊按索引移动，若两处顺序不同，点「影集」会滑到「胶卷」那一格。
 * D60 由三项扩为四项时，顺序按主人指定：首页｜影集｜胶卷｜更多。
 *
 * @see com.filmto.app.core.ui.component.FilmtoDock
 */
enum class AppTab {
    HOME,
    ALBUM,
    FILM,
    MORE,
}
