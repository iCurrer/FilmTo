package com.filmto.app.domain.model

/**
 * 胶卷名字的拼法。**全应用唯一一处**（D43）：胶卷列表卡片、胶卷详情、型号选择器、
 * 建卷页预览、照片卡片上的型号标签、照片详情 —— 任何要显示"品牌 + 型号"的地方
 * 都必须调它。各写一份的结果是"选的时候叫 Kodak Gold 200，别处变成 Kodak Kodak Gold 200"。
 *
 * 规则只有一条：**型号名已经以品牌开头时不重复拼**。用户手打型号时经常写
 * "Kodak Gold 200"（连带品牌），而品牌栏里也有 "Kodak"，直接拼就是双份。
 *
 * 参数可空：数据库里品牌与型号都可能为空（补档的老照片），传进来的是 `String?`。
 * 返回 null 表示两个字段都空 —— 由调用方决定画占位还是整行不画。
 */
fun filmDisplayName(brand: String?, model: String?): String? {
    val brandText = brand?.trim().orEmpty()
    val modelText = model?.trim().orEmpty()
    return when {
        modelText.isEmpty() -> brandText.ifEmpty { null }
        brandText.isEmpty() -> modelText
        modelText.startsWith(brandText, ignoreCase = true) -> modelText
        else -> "$brandText $modelText"
    }
}

/**
 * 预置型号的封面标识。
 *
 * 用枚举而不是裸字符串：数据库里存的是 `name`（同枚举存储约定），而界面上
 * "标识 → drawable"必须是**穷尽**的映射 —— 裸字符串漏一个 key 只会在真机上
 * 静默画成占位图，枚举漏一个分支编译就报错。
 *
 * 新增型号时三处要一起改：这里加成员、`PresetFilmStocks` 加一条、
 * `core/ui/film/FilmCover.kt` 的 when 加一行。
 */
enum class FilmCover {
    GOLD_200,
    PORTRA_400,
    COLORPLUS_200,
    ULTRAMAX_400,
    EKTAR_100,
    FUJIFILM_200,
    FUJIFILM_400,
    HP5_400,
    DELTA_100,
    TRIX_400,
    LUCKY_SHD400,
    LUCKY_COLOR_200,
}

/**
 * 型号库里的一项，建卷页选择器的展示与建卷时的来源。
 *
 * ## 为什么预置型号不是数据库里的行
 *
 * 预置 10 个型号如果 seed 进 `film_stocks`，改一条规格（比如发现 ColorPlus 200
 * 的实际标称张数是 24）就变成一次 schema 迁移；而它们本质是**出厂资料**，
 * 与用户自己建过的型号不在一个生命周期里。所以预置是代码常量（[PresetFilmStocks]），
 * 选择器把"常量 + 库里用户自建过"合并展示，建卷时才按需落库。
 *
 * 代价是"这一条是从哪来的"必须在运行时判断，所以有 [isPreset]。
 *
 * @param key 稳定标识。预置用常量里写死的 slug，自定义用 `custom:<brand>|<model>`——
 *   只用它做 Compose 的 `key`，不落库。
 * @param cover 封面标识，只有预置型号有；自定义型号为 null，界面画占位。
 */
data class FilmStockOption(
    val key: String,
    val brand: String,
    val model: String,
    val iso: Int,
    val filmType: FilmType,
    val format: String,
    val defaultFrameCount: Int,
    val cover: FilmCover?,
    val isPreset: Boolean,
) {

    val displayName: String get() = filmDisplayName(brand, model) ?: model

    /** 与库存行对齐用的键（D55）。见 [stockIdentityKey]。 */
    val identityKey: String get() = stockIdentityKey(brand, model)
}

/**
 * 「同一个型号」的跨表判定键（D55）。
 *
 * 预置型号的 `key` 是常量 slug（`kodak-gold-200`），数据库里的型号行没有这个 slug，
 * 两边**唯一共同的标识就是品牌 + 型号**。所以库存与选择器的对齐一律用这个函数，
 * 不允许各自 `"$brand|$model"` 拼一遍：只要一处忘了 lowercase、一处没 trim，
 * 库存提示就会静默消失——而"提示不出现"和"没有库存"在界面上长得一模一样。
 *
 * 与 `mergeFilmStocks` 的去重口径保持一致（trim + 忽略大小写）。
 */
fun stockIdentityKey(brand: String, model: String): String =
    "${brand.trim().lowercase()}|${model.trim().lowercase()}"

/**
 * 型号选择器的最终列表：预置在前，用户自建过的在后，同型号只留一条。
 *
 * ## 去重按 `(brand, model)` 且预置优先
 *
 * 用户建过一卷 Kodak Gold 200 之后，库里就有了一条 `(Kodak, Gold 200)`。
 * 如果不去重，选择器里会出现两条一模一样的"Kodak Gold 200"，一条有封面一条没有，
 * 用户无法判断该选哪个。留预置那条：它有封面、有正确的 filmType，
 * 并且建卷时会复用库里那条已有记录（`OfflineFilmRollRepository` 按 brand+model 查），
 * 所以选哪条落库结果相同。
 *
 * 比较时 `trim` + 忽略大小写：用户手打 "kodak " 和 "Kodak" 是同一个品牌。
 * 这是纯函数，单测直接覆盖（`FilmStockFilterTest`）。
 */
fun mergeFilmStocks(
    presets: List<FilmStockOption>,
    customs: List<FilmStockOption>,
): List<FilmStockOption> {
    val seen = presets.mapTo(mutableSetOf()) { it.brand.trim().lowercase() to it.model.trim().lowercase() }
    return presets + customs.filter {
        seen.add(it.brand.trim().lowercase() to it.model.trim().lowercase())
    }
}

/**
 * 数据库里的封面标识 → 枚举。
 *
 * 未知值返回 null（界面画占位）而不是抛异常：这列由应用自己写，
 * 出现未知值的唯一原因是版本回退，那时整页崩掉比少一张封面严重得多。
 */
fun filmCoverOf(name: String): FilmCover? = FilmCover.entries.firstOrNull { it.name == name }

/**
 * 型号选择器的过滤：按类型分类 + 关键词搜索。
 *
 * ## 为什么是 domain 而不是 Composable 里的 `filter {}`
 *
 * 两条规则本身不显然，写错的表现又都是"搜不到东西"：
 *
 * 1. **多词都是 AND**：搜 `kodak 400` 要能找到 Kodak Portra 400。
 *    用 `haystack.contains(query)` 匹配会把 "kodak portra 400" 与 "kodak 400" 判成不匹配，
 *    因为中间隔着 Portra。所以按空格拆词，逐词断言。
 * 2. **搜索面包含 ISO 与画幅**：用户记得住"我要一卷 400 的"，记不住型号名的拼法。
 *
 * 这是纯函数，单测直接覆盖（`FilmStockFilterTest`）。
 *
 * @param type null 表示"全部"分类。
 */
fun filterFilmStocks(
    stocks: List<FilmStockOption>,
    query: String,
    type: FilmType?,
): List<FilmStockOption> {
    val terms = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    return stocks.filter { option ->
        (type == null || option.filmType == type) && option.matches(terms)
    }
}

private fun FilmStockOption.matches(terms: List<String>): Boolean {
    if (terms.isEmpty()) return true
    // 小写拼一次就够：品牌型号是 ASCII，ISO/画幅是数字；中文自定义名不受影响
    val haystack = "$brand $model $iso $format".lowercase()
    return terms.all { haystack.contains(it) }
}
