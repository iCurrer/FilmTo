package com.filmto.app.feature.film

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.RollCreationError
import com.filmto.app.domain.model.RollLimits

/**
 * 建卷表单（D40）。
 *
 * 数值字段用 `String`，理由见 `FilmRollDraft`：表单里"空"就是空串，
 * 在 `Int` 与 `String` 之间来回转换会让"用户清空输入框"变成一个必须特判的边界。
 *
 * 三个默认值预填（ISO 400 / 135 / 36）是产品判断而非省事：胶卷绝大多数是这三种，
 * 预填之后用户通常只需要打品牌和型号两栏。填错了直接改数字即可。
 */
data class RollCreateForm(
    val brand: String = "",
    val model: String = "",
    val iso: String = RollLimits.DEFAULT_ISO.toString(),
    val format: String = RollLimits.DEFAULT_FORMAT,
    val nominalFrames: String = RollLimits.DEFAULT_FRAMES.toString(),
    val loadedAt: Long? = null,
    val note: String = "",
) {

    /** 是否填过东西。用来决定返回时要不要弹「放弃这卷？」。 */
    val hasInput: Boolean get() = this != RollCreateForm()
}

/**
 * 建卷页的一次性副作用。
 *
 * 走 effect 而不是 UiState：创建结果只发生一次，放进状态会在旋屏重建时
 * 重放成"又建一卷"——那是会真的多出一条数据的 bug，不是只多一个提示。
 */
sealed interface RollCreateEffect {

    /** 已创建。路由层据此退回列表，列表由 Room 的 Flow 自己刷新。 */
    data class Created(
        val rollId: Long,
        val frameCount: Int,
        val reusedStock: Boolean,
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
