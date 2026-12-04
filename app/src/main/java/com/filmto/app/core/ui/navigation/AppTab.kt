package com.filmto.app.core.ui.navigation

/**
 * 底部 Dock 的三个一级目的地（D17，D43 上移到 core）。
 *
 * ## 为什么从 `feature/home` 搬出来
 *
 * D17 时只有首页用到它，注释里写着「等胶卷页落地、Dock 被多个页面复用时再上移」。
 * 现在胶卷库是一级目的地、Dock 由 `FilmtoApp` 的 shell 统一渲染（不归任何一个页面），
 * 让胶卷页反向 import `feature.home` 是本末倒置。
 *
 * 语义也变了：它不再是「首页底部导航的选项」，而是**整个应用的导航层级**。
 * 一级目的地 = 有 Dock 的页面（首页 / 胶卷库）；二级页面（详情 / 新建 / 编辑 / 设置）没有 Dock。
 *
 * @see com.filmto.app.core.ui.component.FilmtoDock
 */
enum class AppTab {
    HOME,
    FILM,
    MORE,
}
