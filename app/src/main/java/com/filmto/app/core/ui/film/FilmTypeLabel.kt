package com.filmto.app.core.ui.film

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.FilmType

/**
 * 胶片类型 → 文案。
 *
 * 放在 core/ui 而不是 feature：型号选择器（按类型分组）、建卷页封面块、
 * 胶卷详情都要显示它，三处各写一份 when 迟早会出现"选择器写彩色负片、
 * 详情写彩负"。
 *
 * `UNKNOWN` 是**合法值**不是错误态：补录一卷不记得类型的旧卷时它就是真话，
 * 文案写"未标注类型"而不是"未知"——后者读起来像加载失败。
 *
 * 状态的文案在 `core/ui/component/RollStatusLabel.kt`（那边还带胶囊底色），
 * 不要在这里再写一份 `RollStatus.labelRes()`，同名扩展同时 import 会 ambiguity。
 */
@StringRes
fun FilmType.labelRes(): Int = when (this) {
    FilmType.COLOR_NEGATIVE -> R.string.film_type_color_negative
    FilmType.BW_NEGATIVE -> R.string.film_type_bw_negative
    FilmType.COLOR_REVERSAL -> R.string.film_type_color_reversal
    FilmType.BW_REVERSAL -> R.string.film_type_bw_reversal
    FilmType.UNKNOWN -> R.string.film_type_unknown
}
