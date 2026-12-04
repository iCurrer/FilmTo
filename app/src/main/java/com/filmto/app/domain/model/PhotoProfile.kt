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
    /**
     * 所属胶卷。null 表示这张照片独立存在（历史补档、数码片），是合法状态。
     *
     * 与 [frameNo] 是一对：填了帧号就必须有卷，反之不成立——用户可以先挂卷
     * 再考虑挂哪一帧。
     */
    val filmRollId: Long? = null,
    /**
     * 胶卷帧号（1 起的编号，不是 `frame_records.id`）。
     *
     * 传的是**帧号**而不是帧 id：编辑页的选择器按帧号展示，
     * 由 UseCase 负责把它翻译成 `frameId` 并校验该帧确实属于 [filmRollId]。
     */
    val frameNo: Int? = null,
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
    /**
     * 所属胶卷（D40）。三个关联列必须**同进同退**：
     *
     * - 都不为 null：照片挂到某一卷的某一帧，`frameId` 是强关联（DATA_MODEL §2 C1），
     *   详情页的曝光参数从 `frame_records` 取；
     * - 全为 null：独立照片，合法；
     * - 有 `filmRollId` 但 `frameId` / `frameNo` 为 null：只挂了卷没挂帧，合法
     *   （用户记得是这卷拍的，但不记得第几张）。
     *
     * 「有 `frameNo` 没有 `filmRollId`」**不是**合法组合，由 UseCase 拦下——
     * 数据库层没有任何约束阻止它，这种非法态一旦落库，详情页会显示一个
     * 永远点不开的帧号。
     */
    val filmRollId: Long?,
    val frameId: Long?,
    val frameNo: Int?,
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

    /**
     * 填了帧号但没选胶卷（D40）。
     *
     * 「有帧号却没有胶卷」是数据模型里明令禁止的非法态（PRD F1），
     * 但数据库层没有任何约束能阻止它——`frameNo` 与 `filmRollId` 是两个独立可空列。
     * 所以拦在校验里，这是唯一的防线。
     */
    FRAME_WITHOUT_ROLL,

    /**
     * 帧号不属于所选胶卷（D40）。
     *
     * 正常路径不会出现：选择器给的帧一定来自该卷。走到这里说明有 bug
     * （比如切换卷时没清空旧帧号），拦下来比让它落库更安全——
     * 落库后详情页会显示"第 42 帧"而那一卷只有 36 帧。
     */
    FRAME_NOT_IN_ROLL,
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
