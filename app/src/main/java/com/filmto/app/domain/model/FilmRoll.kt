package com.filmto.app.domain.model

/**
 * 胶卷列表的展示模型（D40）。
 *
 * 与 `FilmRollRow`（数据库投影）的区别：这里是 domain 类型，`status` 是枚举而不是
 * 数据库里存的字符串。转换在 Repository 里做一次——**不能把字符串漏到 UI 层**，
 * 否则每个用到状态的地方都要自己 `RollStatus.valueOf()`，写错一个字符串就是运行时崩溃。
 */
data class FilmRollSummary(
    val id: Long,
    val brand: String,
    val model: String,
    val format: String,
    val iso: Int,
    /**
     * 胶片类型（D43）。列表卡片要显示它——只有「Kodak Gold 200 / ISO 200」时，
     * 用户分不清这是彩负还是黑白，而这正是他找某一卷时最先想到的线索。
     */
    val filmType: FilmType,
    /** 型号封面（D43）。null 表示这一卷的型号没有封面（用户自定义型号），卡片画占位。 */
    val cover: FilmCover?,
    /** 本卷实际可拍张数，可能被用户改写（自己分装不足 36 张）。 */
    val nominalFrames: Int,
    val status: RollStatus,
    val loadedAt: Long?,
    val sentAt: Long?,
    val returnedAt: Long?,
    /** 已挂到本卷的照片张数。与 [nominalFrames] 一起显示"12 / 36"，让用户知道还剩多少没导。 */
    val photoCount: Int,
) {

    /**
     * 形如 `Kodak Gold 200`（D43）。
     *
     * 走 [filmDisplayName] 而不是自己拼 `"$brand $model"`：用户手打型号时经常把品牌
     * 一起写进去（brand=Kodak、model=Kodak Gold 200），自己拼会得到
     * `Kodak Kodak Gold 200`。这条规则只能有一份实现。
     */
    val displayName: String
        get() = filmDisplayName(brand, model) ?: model
}

/**
 * 建卷表单的原始输入（D40）。
 *
 * 数值字段（ISO、标称张数）收成 `String` 而不是 `Int`：`TextField` 的 `value`
 * 不接受 null，而在 `Int` 与 `String` 之间来回转换会让"用户清空输入框"变成
 * 一个必须特判的边界（空串转 Int 会抛异常）。**表单里一律是文本**，
 * 转换与校验统一在 `CreateFilmRollUseCase` 里做，与 [PhotoProfileDraft] 同一条思路。
 */
data class FilmRollDraft(
    val brand: String = "",
    val model: String = "",
    val iso: String = "",
    val format: String = "",
    val nominalFrames: String = "",
    val loadedAt: Long? = null,
    val note: String = "",
    /**
     * 胶片类型（D42）。选择预置型号时自动带入，自定义型号时用户选，默认 UNKNOWN。
     *
     * 不参与校验：UNKNOWN 是合法值（"补录旧卷、不记得是彩色还是黑白"）。
     * 数据层也只会把它当展示属性，不据此推断任何东西。
     */
    val filmType: FilmType = FilmType.UNKNOWN,
    /** 封面标识。只有预置型号有；自定义型号为 null，详情页画占位。 */
    val cover: FilmCover? = null,
    /** 相机设备 id，允许为 null（用户可以不选）。 */
    val cameraId: Long? = null,
    /**
     * 冲洗完成日期（可选）。填了它，这卷会以「已冲洗」状态落库（D42）。
     *
     * 建卷时填日期的场景是**补录一卷已经洗完的旧卷**，不是"今天刚送洗"。
     * 状态决策在 [RollStatus] 的五态之上加了一条"初始态"规则，写在
     * `CreateFilmRollUseCase` 里而不是这里——表单只描述输入，不决定落库语义。
     */
    val developedAt: Long? = null,
)

/**
 * 归一化之后的建卷输入，可以直接落库。
 *
 * [note] 的空串已转成 null（理由同 `PhotoProfile`：空字符串会在界面上占一行空白）。
 * [loadedAt] 保持可空：用户可能只记得月份，不填就是 null，不用编一个日期。
 */
data class RollCreation(
    val brand: String,
    val model: String,
    val iso: Int,
    val format: String,
    val nominalFrames: Int,
    val loadedAt: Long?,
    val note: String?,
    val filmType: FilmType,
    val cover: FilmCover?,
    val cameraId: Long?,
    val developedAt: Long?,
    /**
     * 落库时的初始状态。
     *
     * 只有两种取值：`NOT_STARTED`（没填冲洗日期）与 `RETURNED`（填了冲洗日期）。
     * 由 UseCase 算好传进来，Repository **不判断**——它只负责把给定的状态写下去，
     * 状态机规则不属于数据层。
     */
    val initialStatus: RollStatus,
    /** 填了冲洗日期时等于它，否则 null。进入 `RETURNED` 的前置条件（DATA_MODEL §5）。 */
    val returnedAt: Long?,
    /** 同上，与 [returnedAt] 一起构成 `RETURNED` 的前置条件。 */
    val completedAt: Long?,
)

/**
 * 建卷结果。
 *
 * 分四种而不是返回 `Boolean`：四种情况下用户的下一步动作完全不同——
 * 校验没过要改输入、成功要退回列表、写库失败可以重试。
 * 压成一个布尔值，页面只能弹一句"创建失败"，等于什么都没说。
 */
sealed interface RollCreationResult {

    /**
     * 已创建。
     *
     * @param rollId 新卷 id。
     * @param frameCount 一并生成的帧数，等于归一化后的标称张数。
     * @param reusedStock true 表示复用了已存在的型号，false 表示顺带新建了一个型号。
     *   界面上要区分：用户以为自己只建了卷，结果型号库里多了一条，不说明会困惑。
     */
    data class Created(
        val rollId: Long,
        val frameCount: Int,
        val reusedStock: Boolean,
    ) : RollCreationResult

    /** 校验未通过，什么都没写。 */
    data class Invalid(val error: RollCreationError) : RollCreationResult

    /**
     * 型号库里已有同品牌同型号，但 ISO 或画幅不一致，**什么都没写**。
     *
     * 单独一个分支而不是塞进 [Invalid]：它要带上"库里现有什么"才能给出可行动的提示，
     * 而 [RollCreationError] 是枚举，装不下数据。
     */
    data class StockConflict(
        val existingIso: Int,
        val existingFormat: String,
    ) : RollCreationResult

    /** 写库失败（磁盘满、约束冲突）。与校验失败分开：这是可以重试的。 */
    data object Failed : RollCreationResult
}

/**
 * 建卷字段的校验错误。
 *
 * 用枚举而不是直接带中文串：domain 层不持有文案（R1），文案在 `strings.xml`。
 */
enum class RollCreationError {

    /** 品牌为空或只有空格。 */
    BRAND_BLANK,

    /** 型号为空或只有空格。 */
    MODEL_BLANK,

    /** 品牌或型号超长。 */
    TEXT_TOO_LONG,

    /** ISO 不是正整数（空串、文字、小数、负号）。 */
    ISO_INVALID,

    /** ISO 超出 [RollLimits.ISO_RANGE]。 */
    ISO_OUT_OF_RANGE,

    /** 画幅为空。 */
    FORMAT_BLANK,

    /** 标称张数不是正整数。 */
    FRAMES_INVALID,

    /** 标称张数超出 [RollLimits.FRAMES_RANGE]。 */
    FRAMES_OUT_OF_RANGE,

    /** 装卷日期晚于今天。胶片不会在未来装卷。 */
    LOADED_AT_IN_FUTURE,

    /** 冲洗日期晚于今天（D42）。同一条理由：洗不出来的卷不会有未来的冲洗日。 */
    DEVELOPED_AT_IN_FUTURE,

    /**
     * 冲洗日期早于装卷日期（D42）。
     *
     * 这条能拦下绝大多数手误：用户在装卷日期栏打了 2026 而在冲洗日期栏打了 2025。
     * 两个日期都为空或只有一个为空时**不拦**——用户可能只记得其中一个。
     */
    DEVELOPED_BEFORE_LOADED,
}

/**
 * 建卷的字段约束。
 *
 * ISO 上限取 12800 而不是"随便填"：这个字段会用于按感光度筛选，也可能是排序依据，
 * 放一个 999999 进来会让筛选器出现一个孤零零的极端值。下限 1 而不是 0：
 * 胶片没有 ISO 0 这种东西。
 *
 * 标称张数上限 120：120 胶卷按 6×4.5 画幅最多 16 张，4×5 页片一盒 25 张，
 * 而"自己分装"场景最多做到 100 张以上属于极少数。下限 1 是硬边界——
 * 0 帧的卷没有任何意义，还会让"已拍 / 总共"显示成 12 / 0。
 */
object RollLimits {
    val ISO_RANGE = 1..12800
    val FRAMES_RANGE = 1..120
    const val MAX_BRAND_LENGTH = 40
    const val MAX_MODEL_LENGTH = 60
    const val MAX_FORMAT_LENGTH = 12
    const val MAX_NOTE_LENGTH = 500
    const val DEFAULT_FORMAT = "135"
    const val DEFAULT_FRAMES = 36
    const val DEFAULT_ISO = 400
}

/**
 * 编辑页帧选择器的一项。
 *
 * [photoId] 非空表示这一帧已经挂了照片。仍然允许选（一帧多扫描版本是合法场景），
 * 但要在界面上标出来——否则用户会以为自己在把两张照片挤进同一帧。
 */
data class FrameOption(
    val frameId: Long,
    val frameNo: Int,
    val occupied: Boolean,
)

/**
 * 数据层落库的结果（D40）。
 *
 * 分两层而不是让 Repository 直接返回 id：`(brand, model)` 上的唯一索引意味着
 * "建卷"可能撞上一个已存在的型号，而**要不要沿用这个型号是业务判断**，
 * 不能由数据层自己决定。数据层只负责如实报告"撞上了，库里是这么写的"，
 * 由 `CreateFilmRollUseCase` 决定报错还是复用。
 */
sealed interface RollPersistResult {

    /**
     * @param rollId 新卷 id。
     * @param frameCount 一并生成的帧数。
     * @param reusedStock true 表示复用了已有型号，false 表示顺带新建了一个型号。
     */
    data class Created(
        val rollId: Long,
        val frameCount: Int,
        val reusedStock: Boolean,
    ) : RollPersistResult

    /**
     * 型号库里已有同品牌同型号，但属性与本次填写不一致。
     *
     * 带上库里现值，让调用方能写出"库里有 ISO 400 / 135，与本次填写的 ISO 200 不一致"
     * 这种可行动的提示——只说"型号冲突"，用户不知道该改哪一边。
     */
    data class StockConflict(
        val existingIso: Int,
        val existingFormat: String,
    ) : RollPersistResult
}
