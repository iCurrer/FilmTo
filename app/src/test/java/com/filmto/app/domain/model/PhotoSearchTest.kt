package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜索关键词的规则（D49）。
 *
 * 这里守的是**两条路径用同一套规则**：SQL 只拿 `sqlTerm` 去过滤，
 * 内存再用 `matches` 收紧。两边一旦分叉，表现是"库里取回 20 条、界面只标出 17 条"，
 * 用户会以为搜索丢了结果。
 */
class PhotoSearchTest {

    @Test
    fun `首尾空白被去掉`() {
        assertEquals("外滩", PhotoSearch.normalizeQuery("  外滩  "))
    }

    @Test
    fun `连续空白压成一个空格`() {
        // 手机输入法很容易在词之间留双空格，"上海  夜景" 与 "上海 夜景" 必须等价
        assertEquals("上海 夜景", PhotoSearch.normalizeQuery("上海   夜景"))
    }

    @Test
    fun `制表符与换行也算空白`() {
        assertEquals("a b", PhotoSearch.normalizeQuery("a\t\nb"))
    }

    @Test
    fun `超长关键词被截断到上限`() {
        val long = "胶".repeat(PhotoSearch.MAX_QUERY_LENGTH + 30)
        assertEquals(PhotoSearch.MAX_QUERY_LENGTH, PhotoSearch.normalizeQuery(long).length)
    }

    @Test
    fun `只有空白的关键词归一为空串`() {
        assertEquals("", PhotoSearch.normalizeQuery("   "))
    }

    @Test
    fun `空关键词不匹配任何内容`() {
        // 这一条是"别把 LIKE '%%' 交给数据库"的守门测试：
        // 空关键词若算命中，搜索页一打开就是全库
        assertFalse(PhotoSearch.matches("外滩夜景", ""))
        assertFalse(PhotoSearch.matches("外滩夜景", "   "))
    }

    @Test
    fun `内容为空时不匹配`() {
        assertFalse(PhotoSearch.matches(null, "外滩"))
        assertFalse(PhotoSearch.matches("   ", "外滩"))
    }

    @Test
    fun `不区分大小写`() {
        assertTrue(PhotoSearch.matches("Kodak Portra 400", "portra"))
        assertTrue(PhotoSearch.matches("kodak portra 400", "PORTRA"))
    }

    @Test
    fun `匹配的是整词包含而不是任意字符`() {
        assertTrue(PhotoSearch.matches("上海外滩夜景", "外滩夜"))
        assertFalse(PhotoSearch.matches("上海外滩夜景", "北京"))
    }

    @Test
    fun `拆词时丢掉空片段`() {
        // 空片段在 indexOf 里恒返回 0，会把整行从头到尾标成命中
        assertEquals(listOf("上海", "夜景"), PhotoSearch.terms("上海  夜景"))
    }

    @Test
    fun `SQL 关键词取最长的片段`() {
        // 取第一个会让 "a 上海" 变成 LIKE '%a%'，几乎全库都捞回来
        assertEquals("上海", PhotoSearch.sqlTerm("a 上海"))
    }

    @Test
    fun `SQL 关键词在空输入时为空串`() {
        assertEquals("", PhotoSearch.sqlTerm("   "))
    }

    @Test
    fun `多词搜索的 SQL 关键词仍是单个词`() {
        // 保证 SQL 里只会出现一个 LIKE 条件，不会拼出动态 SQL
        assertEquals("Portra", PhotoSearch.sqlTerm("Portra 400"))
    }
}
