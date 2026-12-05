package com.filmto.app.domain.model

/**
 * 预置胶卷型号库（D42）。
 *
 * ## 这是"出厂资料"，不是用户数据
 *
 * 放在代码里而不是 `film_stocks` 表里，理由见 [FilmStockOption] 的 KDoc。
 * 建卷时选中的型号才落库（`OfflineFilmRollRepository` 按 `(brand, model)` 查或建），
 * 所以用户的型号库永远只包含"他自己用过的型号"，不会一上手就多出十条不认识的记录。
 *
 * ## 规格必须是真的
 *
 * 每一条的 ISO / 类型 / 画幅 / 标称张数都是厂商公布值，**不猜**：
 * 这四列会写进卷档案并显示在照片上，写错等于给用户的照片标了错误的感光度。
 * 只收录 135 画幅 36 张装的常见规格——120 与分装卷的标称张数随画幅变化，
 * 属于"用户自己知道"的信息，让他用自定义型号填，比这里写一个 12 更诚实。
 *
 * ## 分色只影响选择器的分组
 *
 * [FilmType] 除了展示，还决定选择器的分组标签。这里只收录彩色负片与黑白负片，
 * 反转片（E-100 之类）留给自定义。
 */
object PresetFilmStocks {

    /** 选择器按这个顺序分组展示；列表内按 [FilmStockOption.key] 的声明顺序。 */
    private val items = listOf(
        preset(
            key = "kodak-gold-200",
            brand = "Kodak",
            model = "Gold 200",
            iso = 200,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.GOLD_200,
        ),
        preset(
            key = "kodak-portra-400",
            brand = "Kodak",
            model = "Portra 400",
            iso = 400,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.PORTRA_400,
        ),
        preset(
            key = "kodak-colorplus-200",
            brand = "Kodak",
            model = "ColorPlus 200",
            iso = 200,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.COLORPLUS_200,
        ),
        preset(
            key = "kodak-ultramax-400",
            brand = "Kodak",
            model = "Ultramax 400",
            iso = 400,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.ULTRAMAX_400,
        ),
        preset(
            key = "kodak-ektar-100",
            brand = "Kodak",
            model = "Ektar 100",
            iso = 100,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.EKTAR_100,
        ),
        preset(
            key = "fujifilm-200",
            brand = "Fujifilm",
            model = "200",
            iso = 200,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.FUJIFILM_200,
        ),
        preset(
            key = "fujifilm-400",
            brand = "Fujifilm",
            model = "400",
            iso = 400,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.FUJIFILM_400,
        ),
        preset(
            key = "lucky-color-200",
            brand = "乐凯",
            model = "彩色 200",
            iso = 200,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.LUCKY_COLOR_200,
        ),
        preset(
            key = "ilford-hp5-400",
            brand = "Ilford",
            model = "HP5 Plus 400",
            iso = 400,
            filmType = FilmType.BW_NEGATIVE,
            cover = FilmCover.HP5_400,
        ),
        preset(
            key = "ilford-delta-100",
            brand = "Ilford",
            model = "Delta 100",
            iso = 100,
            filmType = FilmType.BW_NEGATIVE,
            cover = FilmCover.DELTA_100,
        ),
        preset(
            key = "kodak-trix-400",
            brand = "Kodak",
            model = "Tri-X 400",
            iso = 400,
            filmType = FilmType.BW_NEGATIVE,
            cover = FilmCover.TRIX_400,
        ),
        preset(
            key = "lucky-shd400",
            brand = "乐凯",
            model = "SHD400",
            iso = 400,
            filmType = FilmType.BW_NEGATIVE,
            cover = FilmCover.LUCKY_SHD400,
        ),
    )

    val all: List<FilmStockOption> get() = items

    /**
     * 建卷页的默认选中项。
     *
     * 选 Kodak Gold 200 而不是列表第一条之后随便一个：它是国内最容易买到、
     * 最常作为"第一卷"的彩色负片。默认值存在的意义是"多数人不用改"，
     * 而不是"随便填一个让表单不报错"。
     */
    val default: FilmStockOption get() = items.first()

    private fun preset(
        key: String,
        brand: String,
        model: String,
        iso: Int,
        filmType: FilmType,
        cover: FilmCover,
    ) = FilmStockOption(
        key = key,
        brand = brand,
        model = model,
        iso = iso,
        filmType = filmType,
        // 全部是 135 画幅 36 张装：只收录这一种规格，理由见类注释
        format = RollLimits.DEFAULT_FORMAT,
        defaultFrameCount = RollLimits.DEFAULT_FRAMES,
        cover = cover,
        isPreset = true,
    )
}
