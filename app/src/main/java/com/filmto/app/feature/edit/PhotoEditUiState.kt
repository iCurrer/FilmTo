package com.filmto.app.feature.edit

/**
 * 编辑页的表单值（D39）。
 *
 * 文本字段用 `String` 而不是 `String?`：`TextField` 的 `value` 不接受 null，
 * 每帧在 `orEmpty()` 之间来回转换既啰嗦又容易在清空时漏掉。**"空"在表单里就是空串**，
 * 只有在提交给 UseCase 之前才由它统一归一成 `null` 落库——两者语义不同，转换只做一次。
 *
 * 日期字段是本地时区当天 `00:00` 的毫秒，与库里的存法一致（见 `CalendarDate`）。
 */
data class PhotoEditForm(
    val title: String = "",
    val note: String = "",
    val shotAt: Long? = null,
    val developedAt: Long? = null,
    val locationText: String = "",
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
     * @param frameNo 当前的帧号。本阶段只读展示，**不可编辑**——帧号必须挂在胶卷上，
     *   而建卷功能还没做，允许在这里写会造出「有帧号但没有胶卷」的非法态（D39）。
     */
    data class Content(
        val photoId: Long,
        val form: PhotoEditForm,
        val baseline: PhotoEditForm,
        val frameNo: Int?,
    ) : PhotoEditUiState {

        val isDirty: Boolean get() = form != baseline
    }

    /** 档案已不存在（编辑期间被别处删掉，或从已删除的照片直接进入）。 */
    data object NotFound : PhotoEditUiState

    data object Failed : PhotoEditUiState
}
