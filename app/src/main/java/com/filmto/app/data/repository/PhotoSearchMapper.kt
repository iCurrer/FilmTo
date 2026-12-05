package com.filmto.app.data.repository

import com.filmto.app.data.local.model.PhotoSearchRow
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.PhotoSearchMatch
import com.filmto.app.domain.model.PhotoSearch
import com.filmto.app.domain.model.filmDisplayName

/**
 * 搜索结果行 → 领域命中项（D49）。
 *
 * 单独一个文件而不是塞进 `OfflinePhotoRepository` 的私有方法，只有一个理由：
 * **这里全是纯函数，能被 JVM 单测直接调**。ORM 与 Room 都不在这条路径上，
 * "为什么这一条算命中、为什么那条冒出来却是空的"就都能被测试钉住，
 * 而不是只能靠肉眼在真机上翻。
 */

/**
 * 把一行投影变成命中项；**不匹配就返回 null**（调用方 `mapNotNull` 掉）。
 *
 * 为什么要在内存里再判一次：SQL 只按"最长的那个词"过滤，多词搜索的其余词在这里收紧。
 * 判据与 SQL 用的同一个 [PhotoSearch.matches]，两边不会分叉。
 */
fun PhotoSearchRow.toSearchHit(
    query: String,
    /**
     * 相对路径 → 绝对路径。**必须由调用方注入**（仓储传 `::resolve`）。
     *
     * 为什么做成参数而不是在 mapper 里自己拼：mapper 是纯函数、不认识 `mediaRoot`，
     * 而"绝对路径只在仓储边界产生"是 `ARCHITECTURE` 的既有约定。
     * 默认值给出的是**恒等**，这样单测可以只关心"判命中"而不用准备一个根目录；
     * 代价是**忘了传就会得到相对路径**——所以调用点只有仓储一处，且已加注释。
     */
    resolvers: (String) -> String = { it },
): PhotoSearchHit? {
    val stockLabel = filmDisplayName(filmBrand, filmModel)

    // 「粘起来的一整串」：用户可能跨字段记混（如"上海 400"分属地点与 ISO 语义），
    // 可搜索面必须包含所有可见文本，否则会出现"这条明明写着却搜不到"
    val searchable = listOfNotNull(title, note, stockLabel, locationText)
        .joinToString(" ")

    if (!PhotoSearch.matches(searchable, query)) return null

    val match = when {
        PhotoSearch.matches(title, query) -> PhotoSearchMatch.TITLE
        PhotoSearch.matches(note, query) -> PhotoSearchMatch.NOTE
        PhotoSearch.matches(stockLabel, query) -> PhotoSearchMatch.STOCK
        PhotoSearch.matches(locationText, query) -> PhotoSearchMatch.LOCATION
        else -> PhotoSearchMatch.OTHER
    }

    // 摘录取**命中那一列的原文**。OTHER 没有单独一列可指，留 null（界面退回日期/地点）
    val excerpt = when (match) {
        PhotoSearchMatch.TITLE -> title
        PhotoSearchMatch.NOTE -> note
        PhotoSearchMatch.STOCK -> stockLabel
        PhotoSearchMatch.LOCATION -> locationText
        PhotoSearchMatch.OTHER -> null
    }?.trim()?.takeIf { it.isNotEmpty() }

    return PhotoSearchHit(
        id = id,
        thumbnailPath = resolvers(thumbnailPath),
        width = width,
        height = height,
        title = title,
        note = note,
        stockLabel = stockLabel,
        // 已归帧的照片才标帧号：只挂卷没落帧时 frameNo 也是空的，这里不必额外判断
        frameNo = frameNo,
        shotAt = shotAt,
        locationText = locationText?.takeIf { it.isNotBlank() },
        match = match,
        excerpt = excerpt,
    )
}
