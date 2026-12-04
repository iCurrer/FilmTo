package com.filmto.app.domain.model

/**
 * 搜索用到的两个纯字符串规则（D49）。
 *
 * 它们被单独抽出来、放在 domain 而不是写进 DAO 或界面，是因为**两处必须用同一条规则**：
 * 一处是 SQL 里的 `LIKE '%' || :query || '%'`（决定从库里取哪些行），
 * 一处是内存里的 `matches()`（决定这一行到底算不算命中，以及给界面标出命中的片段）。
 * 两边规则一旦分叉，表现是"库里取回来了 20 条、界面只标出 17 条"——比搜不到更难解释。
 */
object PhotoSearch {

    /**
     * 单次搜索的关键词长度上限。
     *
     * 不是为了"限制"，而是 `LIKE` 无法走索引：关键词每长一个字符，全表扫描的
     * 比较成本就多一份，而胶卷档案的备注可以写几百字。64 字符足够描述一次查找
     * （型号 + 日期 + 地点），再长也不会更精确。
     */
    const val MAX_QUERY_LENGTH = 64

    /**
     * 把用户输入变成查询用的形态：去首尾空白、连续空白压成一个空格、超长截断。
     *
     * 返回空串表示"没在搜"，调用方据此**不要**把空条件拼进 SQL——
     * `LIKE '%%'` 会把全库都算成命中，界面看起来就是"搜索按钮没反应"。
     */
    fun normalizeQuery(raw: String): String =
        raw.trim()
            .replace(WHITESPACE_RUN, " ")
            .take(MAX_QUERY_LENGTH)

    /**
     * 这一行的文本里是否包含整个关键词（不区分大小写）。
     *
     * 语义是**整词包含**而不是分词：用户搜「上海 夜景」时，SQL 侧已经是
     * 「这一行里得同时出现这两个词」的近似（见 `PhotoDao.searchCards` 的注释），
     * 内存侧如果改成按空格拆词逐一匹配，两边就又对不上了。
     */
    fun matches(source: String?, query: String): Boolean {
        val q = normalizeQuery(query)
        if (q.isEmpty() || source.isNullOrBlank()) return false
        return source.contains(q, ignoreCase = true)
    }

    /**
     * 把关键词按空白拆成若干片段，供界面做高亮。
     *
     * 过滤掉空片段：`split` 在连续空白上会吐出空串，而空串在 `indexOf` 里
     * 恒返回 0，会把整行从头到尾标成命中。
     */
    fun terms(query: String): List<String> =
        normalizeQuery(query)
            .split(' ')
            .filter { it.isNotEmpty() }

    /**
     * 供 SQL 侧 `LIKE` 使用的关键词：取**最长的一个片段**。
     *
     * 取最长而不是取第一个：用户搜「a 上海」时取第一个只是一个字母，
     * `LIKE '%a%'` 会把几乎全库都捞回来，再在内存里丢掉——白扫一遍表。
     * 剩余片段由内存侧收紧（见 `PhotoSearchMapper`）。
     *
     * 空关键词返回空串，调用方**必须**先判空，不要把空串交给 SQL：
     * `LIKE '%%'` 匹配一切，界面看起来就是"搜索没生效"。
     */
    fun sqlTerm(query: String): String =
        terms(query).maxByOrNull { it.length } ?: ""

    private val WHITESPACE_RUN = Regex("\\s+")
}

/**
 * 一条搜索命中（D49）。
 *
 * @param match 命中的是哪一类字段。界面据此在副标题里点出"备注里有这段"，
 *   否则用户看着一条标题日期都对不上的结果会怀疑搜索坏了。
 * @param excerpt 命中字段的原文**全文**（不是截断后的）。截断放在界面层做：
 *   多长算"摘要"是排版决定，而 domain 不该知道 24 个字符这种像素级的事。
 */
data class PhotoSearchHit(
    val id: Long,
    val thumbnailPath: String,
    val width: Int,
    val height: Int,
    val title: String?,
    val note: String?,
    val stockLabel: String?,
    val frameNo: Int?,
    val shotAt: Long?,
    val locationText: String?,
    val match: PhotoSearchMatch,
    val excerpt: String?,
)

/** 命中字段。顺序即优先级：从上到下第一个命中的被报出来。 */
enum class PhotoSearchMatch {
    TITLE,
    NOTE,
    STOCK,
    LOCATION,

    /** 只在"整串"里命中（跨字段拼起来才成立），没有单独一列能指向它。 */
    OTHER,
}

