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

    /**
     * 导入完成且有新照片入库（D56）：提示语 + 「归卷」动作。
     *
     * 单独一个效果而不是给 [ShowMessage] 加可选动作：动作按钮带的是**这一批
     * 照片的 id**，属于本次导入的一次性数据；塞进通用提示会让每个提示都
     * 得考虑"要不要带动作"，而真正用到的只有导入这一处。
     *
     * @param photoIds 本次导入入库的照片 id，按导入顺序。
     */
    data class PromptAssign(
        @param:StringRes val messageRes: Int,
        val args: List<Any> = emptyList(),
        val photoIds: List<Long>,
    ) : HomeEffect
}

/**
 * 导入后归卷的底部选择（D56）。
 *
 * 与帧选择器一样独立成状态流：它是"打开/关闭"的弹层，不跟着首页数据走。
 * [Showing] 只持有照片 id，卷列表由 ViewModel 的常驻流提供——
 * 弹层开着的时候建了一卷新卷，列表要能自己长出来。
 */
sealed interface AssignSheetUiState {

    data object Hidden : AssignSheetUiState

    /** @param photoIds 待归卷的照片，按扫描顺序。 */
    data class Showing(val photoIds: List<Long>) : AssignSheetUiState
}
