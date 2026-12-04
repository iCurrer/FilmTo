package com.filmto.app.feature.edit

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.PhotoProfileError
import com.filmto.app.domain.model.PhotoProfileLimits

/**
 * 编辑页的一次性副作用。
 *
 * 和详情页删除一样走 effect 而不是 UiState：保存结果只发生一次，
 * 放进状态会在旋屏重建时重放成"又保存一次 / 又弹一次提示"。
 */
sealed interface PhotoEditEffect {

    /** 已写入。调用方退回详情页，那边的 Room Flow 会自己刷新，不需要额外通知。 */
    data object Saved : PhotoEditEffect

    /** 校验未通过，什么都没写。页面据 [error] 挑文案。 */
    data class Invalid(val error: PhotoProfileError) : PhotoEditEffect

    /** 记录在编辑期间被删除。只能返回，重试没有意义。 */
    data object PhotoGone : PhotoEditEffect

    /** 写库抛异常（磁盘满、数据库被锁）。与校验失败分开：这是可以重试的。 */
    data object SaveFailed : PhotoEditEffect
}

/**
 * 校验错误 → 提示文案。
 *
 * 映射放在 feature 层而不是 domain：`PhotoProfileError` 是纯枚举，
 * 一旦它带上 `@StringRes`，domain 就反向依赖了资源与 Android（R1 违规），
 * 也没法在纯 JVM 单测里构造。
 */
@StringRes
fun PhotoProfileError.messageRes(): Int = when (this) {
    PhotoProfileError.TITLE_TOO_LONG -> R.string.edit_error_title_too_long
    PhotoProfileError.NOTE_TOO_LONG -> R.string.edit_error_note_too_long
    PhotoProfileError.LOCATION_TOO_LONG -> R.string.edit_error_location_too_long
    PhotoProfileError.SHOT_AT_IN_FUTURE -> R.string.edit_error_shot_at_future
    PhotoProfileError.DEVELOPED_BEFORE_SHOT -> R.string.edit_error_developed_before_shot
    PhotoProfileError.FRAME_WITHOUT_ROLL -> R.string.edit_error_frame_without_roll
    PhotoProfileError.FRAME_NOT_IN_ROLL -> R.string.edit_error_frame_not_in_roll
}

/**
 * 需要插进文案的长度上限；不需要参数的错误返回 null。
 *
 * 用户在提示里看到具体的 60/2000/80 才能判断「该删多少」，
 * 只说「标题太长」会让他反复试。
 */
fun PhotoProfileError.messageArg(): Int? = when (this) {
    PhotoProfileError.TITLE_TOO_LONG -> PhotoProfileLimits.MAX_TITLE_LENGTH
    PhotoProfileError.NOTE_TOO_LONG -> PhotoProfileLimits.MAX_NOTE_LENGTH
    PhotoProfileError.LOCATION_TOO_LONG -> PhotoProfileLimits.MAX_LOCATION_LENGTH
    PhotoProfileError.SHOT_AT_IN_FUTURE -> null
    PhotoProfileError.DEVELOPED_BEFORE_SHOT -> null
    PhotoProfileError.FRAME_WITHOUT_ROLL -> null
    PhotoProfileError.FRAME_NOT_IN_ROLL -> null
}
