package com.filmto.app.feature.gallery

/**
 * 图库页的输入事件（用户意图）。
 *
 * 约定：事件只描述「发生了什么」，不描述「怎么改状态」；状态变更一律在 ViewModel 内完成。
 */
sealed interface GalleryEvent {

    /** 重新装载当前页数据。 */
    data object Refresh : GalleryEvent
}
