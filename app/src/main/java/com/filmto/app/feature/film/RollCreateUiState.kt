package com.filmto.app.feature.film

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FilmRollDraft
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.PresetFilmStocks
import com.filmto.app.domain.model.RollCreationError
import com.filmto.app.domain.model.RollLimits

/**
 * 建卷表单（D42 重写）。
 *
 * ## 从「七个手填字段」变成「选一个型号 + 三个可选」
 *
 * D40/D41 的表单要用户手打品牌、型号、ISO、画幅——四个字段里三个是**型号的固有属性**，
 * 用户每次建一卷都要重抄一遍，抄错一次（ISO 400 写成 40）就永久写进卷档案，
 * 之后所有挂在这卷上的照片都带着错误的感光度。
 *
 * 现在 [stock] 是这些属性的**唯一来源**：选型号 → ISO / 类型 / 画幅 / 默认张数一次带入。
 * 表单里只剩三件"这一卷独有"的事：装在哪台相机、哪天装的、什么时候洗的。
 *
 * ## [frames] 是 `Int` 而不是 D41 的 `String`
 *
 * D41 用 `String` 是为了让步进器与"用户直接输入"共用一份状态。现在没有文本输入这条路了，
 * 字符串只剩坏处：每次界面取值都要 `toIntOrNull() ?: 36`，那个 `?:` 就是一个
 * 藏在 UI 里的第二套默认值。收成 `Int` 之后越界只可能来自 [framesStepped] 以外的代码，
 * 而边界夹取就在它里面。
 *
 * @param stock 选中的型号。可空是为了"型号列表还没加载出来"的一帧；
 *   正常路径上它总是非空（默认 Kodak Gold 200），界面据此决定能否提交。
 * @param frames 本卷实际可拍张数。换型号时被重置为该型号的默认张数——
 *   用户改了 24 张之后又换了个型号，沿用 24 是错的，新型号的标称值才是起点。
 * @param loadedAt 装卷日期。默认今天，由 ViewModel 注入（见 `RollCreateViewModel`：
 *   data class 的默认值不能读时钟，否则每次 `copy()` 都会偷偷变成"现在"）。
 * @param developedAt 冲洗完成日期，可选。填了它这卷以「已冲洗」落库，见 `FilmRollDraft`。
 */
data class RollCreateForm(
    val stock: FilmStockOption? = PresetFilmStocks.default,
    val frames: Int = PresetFilmStocks.default.defaultFrameCount,
    val cameraId: Long? = null,
    val loadedAt: Long? = null,
    val developedAt: Long? = null,
    val note: String = "",
) {

    /**
     * 是否动过东西。返回时据此决定要不要弹「放弃这卷？」。
     *
     * 判断的是**与当前默认值不同**，不是"与空白表单不同"——这一页天生有默认值
     * （型号 Gold 200、今天、36 张），拿空白表单比永远是 true。
     *
     * 张数要比 `stock.defaultFrameCount` 而不是常量 36：选了 Portra 之后张数被重置成 36，
     * 此时没改过就是没改过；而如果某个型号默认 24 张，用户没碰它也应该是 false。
     */
    val hasInput: Boolean
        get() = note.isNotBlank() ||
            cameraId != null ||
            developedAt != null ||
            stock != PresetFilmStocks.default ||
            frames != (stock?.defaultFrameCount ?: RollLimits.DEFAULT_FRAMES)

    /** 关联的相机名由界面从相机列表里查，这里只带 id。 */
    val canSubmit: Boolean get() = stock != null
}

/**
 * 加减一张，并夹在 [RollLimits.FRAMES_RANGE] 内。
 *
 * 夹取放在这里而不是让按钮自己判 `enabled`：按钮禁用只解决"点不进去"，
 * 而旋屏恢复出来的越界值、以后可能出现的批量填充都会绕过按钮。
 * 一个函数管住边界，界面只负责长得像步进器。
 */
fun RollCreateForm.framesStepped(delta: Int): RollCreateForm =
    copy(frames = (frames + delta).coerceIn(RollLimits.FRAMES_RANGE))

/**
 * 换型号：型号属性全部跟着换，张数重置为该型号的标称值。
 *
 * **只有张数被重置**，相机 / 日期 / 备注都保留：用户很可能连着建同一批买来的两卷，
 * 换型号只该改型号相关的东西。反过来把相机也清空，等于逼他重选一遍。
 */
fun RollCreateForm.withStock(option: FilmStockOption): RollCreateForm =
    copy(stock = option, frames = option.defaultFrameCount)

/**
 * 表单 → 领域输入。
 *
 * 品牌 / 型号 / ISO / 画幅 / 类型 / 封面全部取自 [stock]，**没有任何一项来自用户手输**，
 * 所以"品牌为空""ISO 写成字母"这类错误在建卷页已经不可达。它们仍然保留在
 * [RollCreationError] 里，因为 `CreateFilmRollUseCase` 是公开 API，别的入口（将来的导入、
 * 恢复草稿）可能构造出不完整的 draft。
 */
fun RollCreateForm.toDraft(): FilmRollDraft = FilmRollDraft(
    brand = stock?.brand.orEmpty(),
    model = stock?.model.orEmpty(),
    iso = stock?.iso?.toString().orEmpty(),
    format = stock?.format.orEmpty(),
    nominalFrames = frames.toString(),
    loadedAt = loadedAt,
    note = note,
    filmType = stock?.filmType ?: FilmType.UNKNOWN,
    cover = stock?.cover,
    cameraId = cameraId,
    developedAt = developedAt,
)

/**
 * 建卷页的一次性副作用。
 *
 * 走 effect 而不是 UiState：创建结果只发生一次，放进状态会在旋屏重建时
 * 重放成"又建一卷"——那是会真的多出一条数据的 bug，不是只多一个提示。
 */
sealed interface RollCreateEffect {

    /** 已创建。路由层据此跳到详情页（D42 起不再是退回列表）。 */
    data class Created(
        val rollId: Long,
        val frameCount: Int,
        val reusedStock: Boolean,
        /**
         * 导入后归卷的那批照片（D56）在建卷后的自动落位结果。
         *
         * null 表示这次建卷没带照片（普通建卷）。非 null 时路由层把结果
         * 翻成一句提示带到详情页——归卷成功也要说，"建完直接进详情、
         * 一格一格数对不对"不算反馈。
         */
        val assignResult: BatchAttachResult? = null,
    ) : RollCreateEffect

    /** 校验未通过，什么都没写。 */
    data class Invalid(val error: RollCreationError) : RollCreateEffect

    /**
     * 型号库里已有同品牌同型号但属性不同。
     *
     * 带上 [modelName] 与库里现值：提示要说清"哪个型号、库里记的是什么"，
     * 否则用户不知道该改 ISO 还是改型号名。
     */
    data class StockConflict(
        val modelName: String,
        val existingIso: Int,
        val existingFormat: String,
    ) : RollCreateEffect

    /** 写库失败（磁盘满、约束冲突）。与校验失败分开：这是可以重试的。 */
    data object Failed : RollCreateEffect
}

/**
 * 校验错误 → 提示文案。
 *
 * 映射放在 feature 层而不是 domain：`RollCreationError` 是纯枚举，
 * 一旦它带上 `@StringRes`，domain 就反向依赖了资源与 Android（ARCHITECTURE R1），
 * 也没法在纯 JVM 单测里构造。
 */
@StringRes
fun RollCreationError.messageRes(): Int = when (this) {
    RollCreationError.BRAND_BLANK -> R.string.roll_error_brand_blank
    RollCreationError.MODEL_BLANK -> R.string.roll_error_model_blank
    RollCreationError.TEXT_TOO_LONG -> R.string.roll_error_text_too_long
    RollCreationError.ISO_INVALID -> R.string.roll_error_iso_invalid
    RollCreationError.ISO_OUT_OF_RANGE -> R.string.roll_error_iso_range
    RollCreationError.FORMAT_BLANK -> R.string.roll_error_format_blank
    RollCreationError.FRAMES_INVALID -> R.string.roll_error_frames_invalid
    RollCreationError.FRAMES_OUT_OF_RANGE -> R.string.roll_error_frames_range
    RollCreationError.LOADED_AT_IN_FUTURE -> R.string.roll_error_loaded_at_future
    RollCreationError.DEVELOPED_AT_IN_FUTURE -> R.string.roll_error_developed_at_future
    RollCreationError.DEVELOPED_BEFORE_LOADED -> R.string.roll_error_developed_before_loaded
}

/**
 * 需要插进文案的范围值。
 *
 * 用户在提示里看到具体的 `1–12800` 才能在改的时候有目标，
 * 只说「感光度不在范围内」他会一直试。
 */
fun RollCreationError.messageArgs(): List<Int> = when (this) {
    RollCreationError.ISO_OUT_OF_RANGE ->
        listOf(RollLimits.ISO_RANGE.first, RollLimits.ISO_RANGE.last)

    RollCreationError.FRAMES_OUT_OF_RANGE ->
        listOf(RollLimits.FRAMES_RANGE.first, RollLimits.FRAMES_RANGE.last)

    else -> emptyList()
}
