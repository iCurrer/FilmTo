package com.filmto.app.feature.home

/**
 * 底部导航的三个入口（D17）。
 *
 * 定义在 feature/home 内部而不是 core：目前只有首页用到它。
 * 等到「胶卷」页落地、Dock 被多个页面复用时，再上移到 `core/ui/component`——
 * 提前抽象会逼着后来者遵守一个还没经过验证的形状。
 */
enum class HomeTab {
    HOME,
    FILM,
    MORE,
}
