package com.filmto.app.feature.home

import androidx.annotation.StringRes
import com.filmto.app.domain.model.HomeSummary
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.model.PhotoCard

/**
 * 首页可见状态。
 *
 * 用 sealed interface 表达**互斥**的三态，而不是 `isLoading/isEmpty/hasError` 三个布尔标志：
 * 标志位组合出的"加载中又有错误"这类无效状态，是界面闪烁与逻辑分支爆炸的根源
 * （ARCHITECTURE §3.1）。
 */
sealed interface HomeUiState {

    data object Loading : HomeUiState

    /**
     * 数据已就绪。空库不是独立状态，而是 [cards] 为空——统计条仍需显示 0，
     * 若拆成独立的 Empty 状态，会出现"空态下统计条消失"的错位。
     *
     * @param layoutMode 照片墙排布方式（D29）。放在 Content 里而不是全局状态：
     *   加载中/失败态没有照片墙，讨论排布没有意义。
     */
    data class Content(
        val summary: HomeSummary,
        val cards: List<PhotoCard>,
        val layoutMode: LayoutMode = LayoutMode.DEFAULT,
    ) : HomeUiState

    data object Failed : HomeUiState
}

/**
 * 一次性副作用：弹提示等"发生过就不该重复"的动作。
 *
 * 不放进 [HomeUiState]：状态会在旋转屏幕时重放，错误提示会跟着再弹一次
 * （ARCHITECTURE §3.1）。
 */
sealed interface HomeEffect {

    /**
     * @param args 文案占位符参数。副作用的文案在收集端解析，
     *   这样 ViewModel 不需要持有 Context（R4）。
     */
    data class ShowMessage(
        @param:StringRes val messageRes: Int,
        val args: List<Any> = emptyList(),
    ) : HomeEffect
}
