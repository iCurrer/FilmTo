package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 型号跨表对齐键（D55）。
 *
 * 这组用例守的是一个**静默失效**：库存提示靠 `stockIdentityKey` 把库存行与型号选项连起来，
 * 键拼法一处分歧，表现就是「剩 N 卷」不出现——而"不出现"与"没库存"在界面上完全一样，
 * 真机上根本看不出是 bug。所以拼法必须唯一，且这条唯一性要被断言钉住。
 */
class StockIdentityKeyTest {

    @Test
    fun `品牌与型号大小写和空白不影响对齐`() {
        // 用户手打型号时容易带前导空格、把 kodak 写成 KODAK
        val a = stockIdentityKey("Kodak", "Gold 200")
        val b = stockIdentityKey("  kodak ", " gold 200  ")
        assertEquals(a, b)
    }

    @Test
    fun `同品牌不同型号必须分开`() {
        assertNotEquals(
            stockIdentityKey("Kodak", "Gold 200"),
            stockIdentityKey("Kodak", "Portra 400"),
        )
    }

    @Test
    fun `预置型号的选项键与库存键是同一套拼法`() {
        // 预置的 key 是常量 slug，数据库里没有这个值，所以两边的公共标识只能是品牌型号
        PresetFilmStocks.all.forEach { option ->
            assertEquals(
                "预置型号 ${option.displayName} 的 identityKey 与手工拼法不一致",
                option.identityKey,
                stockIdentityKey(option.brand, option.model),
            )
        }
    }

    @Test
    fun `相同品牌型号的两条选项指向同一个键`() {
        // 预置与用户自建的同一型号在列表里会去重，但如果将来不去重，
        // 它们也必须指向同一行库存，否则同一型号会显示出两个不同的剩余量
        val preset = PresetFilmStocks.all.first()
        val custom = preset.copy(key = "custom:${preset.brand}|${preset.model}", isPreset = false)
        assertEquals(preset.identityKey, custom.identityKey)
    }
}
