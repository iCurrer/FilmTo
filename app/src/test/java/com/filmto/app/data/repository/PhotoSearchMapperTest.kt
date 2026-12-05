package com.filmto.app.data.repository

import com.filmto.app.data.local.model.PhotoSearchRow
import com.filmto.app.domain.model.PhotoSearchMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜索结果行的判定与"命中在哪一列"（D49）。
 *
 * 这段逻辑是**纯函数**，所以它能被 JVM 单测直接覆盖——SQL 取回什么由 DAO 决定，
 * 但"这一行到底算不算命中""为什么算命中"全在这里。这也是本轮唯一能自动化验证的
 * 搜索行为（Room 无法在 JVM 上跑）。
 */
class PhotoSearchMapperTest {

    private fun row(
        id: Long = 1,
        title: String? = null,
        note: String? = null,
        brand: String? = null,
        model: String? = null,
        location: String? = null,
        frameNo: Int? = null,
        shotAt: Long? = null,
    ) = PhotoSearchRow(
        id = id,
        // 相对路径：与真实库里存的形式一致（`2026/12/xxx_thumb.jpg`）
        thumbnailPath = "2026/12/thumb.jpg",
        width = 1200,
        height = 800,
        title = title,
        note = note,
        filmBrand = brand,
        filmModel = model,
        shotAt = shotAt,
        locationText = location,
        frameNo = frameNo,
    )

    @Test
    fun `标题命中时命中位置报标题`() {
        val hit = row(title = "外滩夜景").toSearchHit("外滩")
        assertNotNull(hit)
        assertEquals(PhotoSearchMatch.TITLE, hit!!.match)
        assertEquals("外滩夜景", hit.excerpt)
    }

    @Test
    fun `备注命中时命中位置报备注`() {
        val hit = row(title = "雨后", note = "外滩第三根灯柱下等了两小时").toSearchHit("外滩")
        assertEquals(PhotoSearchMatch.NOTE, hit!!.match)
    }

    @Test
    fun `型号命中时命中位置报型号`() {
        val hit = row(brand = "Kodak", model = "Portra 400").toSearchHit("portra")
        assertEquals(PhotoSearchMatch.STOCK, hit!!.match)
        // 型号名必须是拼好的 "Kodak Portra 400"，不是只有 model（D43 的 filmDisplayName 口径）
        assertEquals("Kodak Portra 400", hit.excerpt)
    }

    @Test
    fun `地点命中时命中位置报地点`() {
        val hit = row(location = "上海").toSearchHit("上海")
        assertEquals(PhotoSearchMatch.LOCATION, hit!!.match)
    }

    @Test
    fun `只挂卷没落帧的照片也能被搜到，但命中位置不会指向帧`() {
        val hit = row(brand = "Ilford", model = "HP5 Plus", frameNo = null).toSearchHit("hp5")
        assertNotNull(hit)
        assertNull(hit!!.frameNo)
    }

    @Test
    fun `跨字段才成立的多词搜索不会被判命中`() {
        // 这是**有意的边界**，写下来是为了别哪天"顺手改成模糊匹配"。
        //
        // 内存判据是"整串包含整个关键词"：用户输入「上海 Portra」时，整串里两段之间
        // 隔着空格、顺序也不一定对得上，所以判不中；而 SQL 侧取的是最长的那个词
        // （`sqlTerm` = "Portra"），取回的行在这里被判不中，结果是"该出现的没出现"。
        //
        // 取舍：宁可少给，不可多给。多词正确实现要分词 + 逐词匹配 + 记命中位置，
        // 而搜索 MVP 的用途是"输一个词就能定位到那张照片"。要支持多词，
        // 必须同时改这里与 `PhotoSearch.matches`，别只改一边
        val hit = row(brand = "Kodak", model = "Portra 400", location = "上海").toSearchHit("上海 Portra")
        assertNull(hit)
    }

    @Test
    fun `单个词可以命中任意一列`() {
        // 上一条的对照：单词必须跨列都能命中，否则"搜上海"会漏掉型号写对但地点为空的照片
        val byStock = row(brand = "Kodak", model = "Portra 400")
        assertEquals(PhotoSearchMatch.STOCK, byStock.toSearchHit("portra")!!.match)

        val byLocation = row(brand = "Kodak", model = "Portra 400", location = "上海")
        assertEquals(PhotoSearchMatch.LOCATION, byLocation.toSearchHit("上海")!!.match)
    }

    @Test
    fun `完全不含关键词的行被丢弃`() {
        assertNull(row(title = "雨后", note = "在家里").toSearchHit("外滩"))
    }

    @Test
    fun `空关键词不产生任何命中`() {
        // 与 PhotoSearch.matches 同一条规则：空词返回空而不是全库
        assertNull(row(title = "外滩夜景").toSearchHit(""))
        assertNull(row(title = "外滩夜景").toSearchHit("   "))
    }

    @Test
    fun `空白地点不会被当成命中位置`() {
        val hit = row(title = "外滩", location = "   ").toSearchHit("外滩")
        assertEquals(PhotoSearchMatch.TITLE, hit!!.match)
        assertNull(hit.locationText)
    }

    @Test
    fun `原文与摘要分开保存`() {
        // excerpt 是命中列的原文全文；截断成 24 字符是界面层的事（domain 不该知道像素）
        val longNote = "外滩".repeat(40)
        val hit = row(note = longNote).toSearchHit("外滩")
        assertEquals(longNote, hit!!.excerpt)
        assertTrue(hit.excerpt!!.length > 24)
    }

    /**
     * **真机验收 D49 补的回归用例。**
     *
     * 线上表现：搜索页缩略图全是灰块，照片墙正常。
     * 根因是 `search()` 忘了把库里的**相对**路径解析成绝对路径——
     * `File("2026/12/xxx_thumb.jpg")` 在进程工作目录（`/`）下当然不存在。
     *
     * 这条守的是"路径必须经过调用方注入的解析器"，不是"返回了非空字符串"。
     */
    @Test
    fun `缩略图路径会经过调用方注入的解析器`() {
        val hit = row(title = "外滩").toSearchHit(
            query = "外滩",
            resolvers = { relative -> "/data/user/0/app/files/media/$relative" },
        )

        assertEquals(
            "/data/user/0/app/files/media/2026/12/thumb.jpg",
            hit!!.thumbnailPath,
        )
    }

    @Test
    fun `不传解析器时原样返回相对路径`() {
        // 默认恒等是刻意的：mapper 是纯函数、不认识 mediaRoot。
        // 把默认行为写死，将来谁改了会在这里暴露
        val hit = row(title = "外滩").toSearchHit("外滩")
        assertEquals("2026/12/thumb.jpg", hit!!.thumbnailPath)
    }
}
