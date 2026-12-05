package com.filmto.app.core.ui.film

import androidx.annotation.DrawableRes
import com.filmto.app.R
import com.filmto.app.domain.model.FilmCover

/**
 * 封面标识 → 本地资源。
 *
 * ## 为什么是穷尽 when 而不是 map
 *
 * `when` 少一个分支编译就报错，`mapOf` 少一个键只会在真机上静默画成占位图。
 * 新增型号时 IDE 会直接把这里标红，不会等到用户看见一张空白卡。
 *
 * ## 资源规格
 *
 * `drawable-nodpi/film_cover_*.jpg`：1080×720（3:2），JPG q82，单张 61–87 KB，10 张共 686 KB。
 * 放 `nodpi` 是因为它按 `ContentScale.Crop` 铺满固定比例的容器，不需要按 density 出多套；
 * 放 `drawable` 反而会被系统按屏幕密度放大，多占一份内存。
 *
 * 原图（1920×1280 PNG）留在 `docs/reference/design/covers/`，不进 APK。
 *
 * ## 图片来源
 *
 * AI 生成的产品插画，**不是官方产品摄影**，见 `docs/reference/design/cover-brief.md`。
 * 图上印的型号文字由出图方直接画进位图，App 不叠加任何文字——所以换图只需换文件，
 * 这里的枚举不用动。
 */
@DrawableRes
fun FilmCover.drawableRes(): Int = when (this) {
    FilmCover.GOLD_200 -> R.drawable.film_cover_gold_200
    FilmCover.PORTRA_400 -> R.drawable.film_cover_portra_400
    FilmCover.COLORPLUS_200 -> R.drawable.film_cover_colorplus_200
    FilmCover.ULTRAMAX_400 -> R.drawable.film_cover_ultramax_400
    FilmCover.EKTAR_100 -> R.drawable.film_cover_ektar_100
    FilmCover.FUJIFILM_200 -> R.drawable.film_cover_fujifilm_200
    FilmCover.FUJIFILM_400 -> R.drawable.film_cover_fujifilm_400
    FilmCover.HP5_400 -> R.drawable.film_cover_hp5_400
    FilmCover.DELTA_100 -> R.drawable.film_cover_delta_100
    FilmCover.TRIX_400 -> R.drawable.film_cover_trix_400
    FilmCover.LUCKY_SHD400 -> R.drawable.film_cover_lucky_shd400
    FilmCover.LUCKY_COLOR_200 -> R.drawable.film_cover_lucky_color_200
}

/** 可空的便捷版本：自定义型号没有封面，调用方据此决定画占位。 */
@DrawableRes
fun FilmCover?.drawableResOrNull(): Int? = this?.drawableRes()
