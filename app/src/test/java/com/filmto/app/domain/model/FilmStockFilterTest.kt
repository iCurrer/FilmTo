package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 型号选择器的过滤与合并（D42）。
 *
 * 这两个函数写错的表现都是**"搜不到东西"**，而且很难被自己发现——
 * 开发时用手边的 Kodak 试是通的，用户搜 "Kodak 400" 就空了。
 *
 * 三条规则各有一组用例：
 * 1. 多词是 AND（"kodak 400" 要能找到 Kodak Portra 400，中间隔着 Portra）；
 * 2. 搜索面包含 ISO 与画幅（用户记得住"要一卷 400 的"，记不住型号拼法）；
 * 3. 合并去重按 `(brand, model)` 且预置优先（否则选择器里会出现两条一模一样的 Gold 200）。
 */
class FilmStockFilterTest {

    private val presets = PresetFilmStocks.all

    @Test
    fun `空条件返回全部`() {
        assertEquals(presets, filterFilmStocks(presets, query = "", type = null))
        assertEquals(presets, filterFilmStocks(presets, query = "   ", type = null))
    }

    @Test
    fun `按彩色负片分类只留彩负`() {
        val result = filterFilmStocks(presets, query = "", type = FilmType.COLOR_NEGATIVE)
        assertEquals(8, result.size)
        assertTrue(result.all { it.filmType == FilmType.COLOR_NEGATIVE })
    }

    @Test
    fun `按黑白负片分类只留黑白`() {
        val result = filterFilmStocks(presets, query = "", type = FilmType.BW_NEGATIVE)
        assertEquals(4, result.size)
        assertTrue(result.all { it.filmType == FilmType.BW_NEGATIVE })
    }

    @Test
    fun `搜品牌`() {
        val result = filterFilmStocks(presets, query = "fuji", type = null)
        assertEquals(2, result.size)
        assertTrue(result.all { it.brand == "Fujifilm" })
    }

    @Test
    fun `搜型号片段`() {
        val result = filterFilmStocks(presets, query = "portra", type = null)
        assertEquals(1, result.size)
        assertEquals("Kodak Portra 400", result.first().displayName)
    }

    @Test
    fun `多词是 AND 而不是整串匹配`() {
        // 这是最容易写错的一条：haystack.contains("kodak 400") 对
        // "Kodak Portra 400" 是 false，因为中间隔着 Portra
        val result = filterFilmStocks(presets, query = "kodak 400", type = null)
        // Tri-X 400 也是 Kodak 的：这一条正是"手算容易漏、写错就搜不到"的证据
        assertEquals(3, result.size)
        assertTrue(result.any { it.model == "Portra 400" })
        assertTrue(result.any { it.model == "Ultramax 400" })
        assertTrue(result.any { it.model == "Tri-X 400" })
    }

    @Test
    fun `搜 ISO 数字`() {
        // 用户记得住"要一卷 400 的"，记不住型号名的拼法
        val result = filterFilmStocks(presets, query = "100", type = null)
        assertEquals(2, result.size)
        assertTrue(result.all { it.iso == 100 })
    }

    @Test
    fun `大小写不敏感`() {
        assertEquals(
            filterFilmStocks(presets, query = "KODAK", type = null),
            filterFilmStocks(presets, query = "kodak", type = null),
        )
    }

    @Test
    fun `分类与搜索同时生效`() {
        // "400" 在彩负里有三卷（Portra / Ultramax / Fujifilm 400），黑白里有两卷（HP5 / Tri-X）
        val colorOnly = filterFilmStocks(presets, query = "400", type = FilmType.COLOR_NEGATIVE)
        assertEquals(3, colorOnly.size)

        val bwOnly = filterFilmStocks(presets, query = "400", type = FilmType.BW_NEGATIVE)
        assertEquals(3, bwOnly.size)
        assertTrue(bwOnly.any { it.model == "Tri-X 400" })
        assertTrue(bwOnly.any { it.model == "HP5 Plus 400" })
        assertTrue(bwOnly.any { it.model == "SHD400" })
    }

    @Test
    fun `新增乐凯两款能被品牌与型号搜到`() {
        val lucky = filterFilmStocks(presets, query = "乐凯", type = null)
        assertEquals(2, lucky.size)
        assertTrue(lucky.any { it.model == "SHD400" && it.iso == 400 && it.filmType == FilmType.BW_NEGATIVE })
        assertTrue(lucky.any { it.model == "彩色 200" && it.iso == 200 && it.filmType == FilmType.COLOR_NEGATIVE })

        // 中文型号片段同样走 contains，不需要额外索引
        assertEquals(1, filterFilmStocks(presets, query = "shd400", type = null).size)
        assertEquals(1, filterFilmStocks(presets, query = "彩色", type = null).size)
    }

    @Test
    fun `搜不到时返回空表而不是全部`() {
        // 返回全部会让"没有匹配的型号"这句文案永远不出现，用户以为搜索没生效
        assertTrue(filterFilmStocks(presets, query = "zzzz", type = null).isEmpty())
    }

    @Test
    fun `预置与自定义按品牌型号去重且预置优先`() {
        val custom = FilmStockOption(
            key = "custom:kodak|gold 200",
            brand = "Kodak",
            model = "Gold 200",
            iso = 200,
            filmType = FilmType.UNKNOWN,
            format = "135",
            defaultFrameCount = 36,
            cover = null,
            isPreset = false,
        )
        val merged = mergeFilmStocks(presets = presets, customs = listOf(custom))

        assertEquals(presets.size, merged.size)
        // 留预置那条：它有封面、有正确的 filmType；建卷时会复用库里那行，落库结果相同
        assertTrue(merged.first { it.key == "kodak-gold-200" }.isPreset)
    }

    @Test
    fun `自定义型号大小写与空格不同也算重复`() {
        val custom = FilmStockOption(
            key = "custom:KODAK |GOLD 200 ",
            brand = "KODAK ",
            model = "gold 200",
            iso = 200,
            filmType = FilmType.UNKNOWN,
            format = "135",
            defaultFrameCount = 36,
            cover = null,
            isPreset = false,
        )
        assertEquals(presets.size, mergeFilmStocks(presets, listOf(custom)).size)
    }

    @Test
    fun `用户自建的新型号追加在预置之后`() {
        val custom = FilmStockOption(
            key = "custom:lomography|color 800",
            brand = "Lomography",
            model = "Color 800",
            iso = 800,
            filmType = FilmType.UNKNOWN,
            format = "135",
            defaultFrameCount = 36,
            cover = null,
            isPreset = false,
        )
        val merged = mergeFilmStocks(presets, listOf(custom))

        assertEquals(presets.size + 1, merged.size)
        assertEquals(custom, merged.last())
    }
}
