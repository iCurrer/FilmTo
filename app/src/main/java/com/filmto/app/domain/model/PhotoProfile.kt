package com.filmto.app.domain.model

/**
 * 编辑页提交的原始输入（D39）。
 *
 * 字段全是可空字符串，**未做任何清洗**：用户可能输入全空格、可能留空、
 * 也可能粘贴带换行的内容。归一化与校验统一在 `UpdatePhotoProfileUseCase` 里做，
 * 页面只负责搬运文本，避免同一套规则在 UI 和 domain 各写一遍。
 *
 * 日期是本地时区当天 `00:00` 的毫秒（见 `CalendarDate`），不是 [java.util.Date] 的任意时刻：
 * 拍摄日期对胶片照片本就只精确到天，存时分秒会让详情页显示成「零点拍的」假时间。
 */
data class PhotoProfileDraft(
    val title: String? = null,
    val note: String? = null,
    val shotAt: Long? = null,
    val developedAt: Long? = null,
    val locationText: String? = null,
)

/**
 * 归一化之后的档案字段，可以直接落库。
 *
 * 与 [PhotoProfileDraft] 的区别只有一条，但这条很关键：
 * **空串一律变成 `null`，不是空字符串**。`title = ""` 会让卡片渲染一个零高度的空标题行，
 * 而 `title = null` 会让详情页整行不画（`PhotoDetailScreen` 的缺失字段处理）。
 * 用户点「清空」的心理预期是「这一行消失」，不是「这一行变成空白」。
 */
data class PhotoProfile(
    val title: String?,
    val note: String?,
    val shotAt: Long?,
    val developedAt: Long?,
    val locationText: String?,
)

/**
 * 保存档案的结果。
 *
 * 分三种而不是返回 `Boolean`：三种情况用户的下一步动作完全不同——
 * 校验失败要改输入、记录不存在只能返回、保存成功会自动退回详情页。
 * 压成一个布尔值，页面就只能弹一句「保存失败」，等于什么都没说。
 */
sealed interface PhotoProfileUpdateResult {

    /** 已写入。调用方可以退回详情页，那边由 Room 的 Flow 自己刷新。 */
    data object Saved : PhotoProfileUpdateResult

    /**
     * 校验未通过，什么都没写。
     *
     * @param error 具体哪一条没过，页面据它挑提示文案。
     */
    data class Invalid(val error: PhotoProfileError) : PhotoProfileUpdateResult

    /** 目标记录已不存在（编辑期间被另一处删除）。 */
    data object NotFound : PhotoProfileUpdateResult
}

/**
 * 档案字段的校验错误。
 *
 * 用枚举而不是直接带中文串：domain 层不持有文案，文案在 `strings.xml` 里，
 * 否则多语言和 lint 的硬编码字符串检查都会出问题。
 */
enum class PhotoProfileError {

    /** 标题超过 [PhotoProfileLimits.MAX_TITLE_LENGTH]。 */
    TITLE_TOO_LONG,

    /** 备注超过 [PhotoProfileLimits.MAX_NOTE_LENGTH]。 */
    NOTE_TOO_LONG,

    /** 拍摄地点超过 [PhotoProfileLimits.MAX_LOCATION_LENGTH]。 */
    LOCATION_TOO_LONG,

    /** 拍摄日期晚于今天。胶片不会在未来拍。 */
    SHOT_AT_IN_FUTURE,

    /** 冲洗日期早于拍摄日期。逻辑上不可能，属于确定性错误而非「记不清」。 */
    DEVELOPED_BEFORE_SHOT,
}

/**
 * 字段长度上限。
 *
 * 数值取「够用且不至于把详情页撑爆」的量级，不是数据库限制——Room 的 TEXT 列没有长度约束，
 * 这里是产品约束：标题一行显示不下就被省略号截断，写 500 字没有意义。
 */
object PhotoProfileLimits {
    const val MAX_TITLE_LENGTH = 60
    const val MAX_NOTE_LENGTH = 2000
    const val MAX_LOCATION_LENGTH = 80
}
