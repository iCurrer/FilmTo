package com.filmto.app.feature.edit

import com.filmto.app.domain.model.FrameOption

/**
 * 编辑页的表单值（D39 / D40）。
 *
 * 文本字段用 `String` 而不是 `String?`：`TextField` 的 `value` 不接受 null，
 * 每帧在 `orEmpty()` 之间来回转换既啰嗦又容易在清空时漏掉。**"空"在表单里就是空串**，
 * 只有在提交给 UseCase 之前才由它统一归一成 `null` 落库——两者语义不同，转换只做一次。
 *
 * 日期字段是本地时区当天 `00:00` 的毫秒，与库里的存法一致（见 `CalendarDate`）。
 *
 * 关联字段（D40）用可空 id 而不是文本：它们只能从已有数据里选，不能手打。
 * [frameNo] 存的是**帧号**（1 起的编号）而不是 `frameId`——选择器展示的是"第 12 帧"，
 * 由 UseCase 负责翻译成强关联列，页面不关心数据库主键。
 */
data class PhotoEditForm(
    val title: String = "",
    val note: String = "",
    val shotAt: Long? = null,
    val developedAt: Long? = null,
    val locationText: String = "",
    val filmRollId: Long? = null,
    val frameNo: Int? = null,
)

/**
 * 编辑页状态。
 *
 * [Content] 同时存 `form` 与 `baseline`：只存一个 form 无法判断"有没有改过"，
 * 而"没改过就返回"必须直接放行，不然每次退出都弹一次「放弃修改？」会让对话框本身变成噪音。
 */
sealed interface PhotoEditUiState {

    data object Loading : PhotoEditUiState

    /**
     * @param form 用户当前输入。
     * @param baseline 打开页面时的原值，用于判断是否脏。
     */
    data class Content(
        val photoId: Long,
        val form: PhotoEditForm,
        val baseline: PhotoEditForm,
    ) : PhotoEditUiState {

        val isDirty: Boolean get() = form != baseline
    }

    /** 档案已不存在（编辑期间被别处删掉，或从已删除的照片直接进入）。 */
    data object NotFound : PhotoEditUiState

    data object Failed : PhotoEditUiState
}

/**
 * 编辑页的两个下拉数据源（D40）。
 *
 * 单独一个类而不是塞进 [PhotoEditUiState]：`frames` 依赖 `form.filmRollId`，
 * 放进同一个 UiState 就构成"状态依赖自己"的循环，只能在每次 `updateForm` 里
 * 手动维护两份列表。用独立的流，换卷时 `flatMapLatest` 自动取消旧订阅。
 *
 * @param rolls 可选的全部胶卷。空列表时「所属胶卷」行显示"还没有胶卷"并禁用。
 * @param frames 当前所选卷的帧。`form.filmRollId` 为 null 时为空。
 */
data class PhotoEditOptions(
    val rolls: List<PhotoEditRollOption>,
    val frames: List<FrameOption>,
) {

    companion object {
        val Empty = PhotoEditOptions(rolls = emptyList(), frames = emptyList())
    }
}

/**
 * 胶卷选择项。
 *
 * 不从 `FilmRollSummary` 直接复用而是在这一层转一次：编辑页只需要
 * "id + 显示名 + 副标题"，而 `FilmRollSummary` 带着 sentAt / returnedAt / photoCount
 * 等一概用不上的字段。少一点字段，`@Preview` 造数据时也少写几行。
 */
data class PhotoEditRollOption(
    val id: Long,
    val label: String,
    /** 形如 `135 · ISO 400`，用来区分同型号不同画幅的卷。 */
    val detail: String,
)
