package com.filmto.app.feature.home

/**
 * 用户意图。事件只描述"发生了什么"，不携带业务判断结果。
 */
sealed interface HomeEvent {

    data object SearchClick : HomeEvent

    data object SettingsClick : HomeEvent

    /** 读取失败后的重试。 */
    data object RetryClick : HomeEvent

    /** 系统照片选择器返回的结果（URI 字符串，避免 domain 依赖 Android 类型）。 */
    data class ImportUris(val uris: List<String>) : HomeEvent

    data class CardClick(val photoId: Long) : HomeEvent

    data class TabSelect(val tab: HomeTab) : HomeEvent
}
