package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 胶卷库的状态筛选与计数（D43 建立，D47 增至四个桶）。
 *
 * 这几条规则写错的表现都是**"卷不见了"**：用户点了「已冲洗」看到空白，
 * 以为自己的卷被删了。而它极难在开发时被发现——手边只有两三卷，
 * 恰好都在同一个桶里时，几个 chip 怎么点都正常。
 *
 * 三组用例：
 * 1. 桶的归属（谁进「拍摄中」、谁进「冲洗中」、谁进「已冲洗」）；
 * 2. 四个桶完整覆盖五态（恒等式，不是"当前可达"的近似）；
 * 3. 名字拼法（`filmDisplayName`）的三种退化：只有品牌、只有型号、型号已含品牌。
 */
class FilmRollFilterTest {

    private fun roll(
        id: Long,
        status: RollStatus,
        brand: String = "Kodak",
        model: String = "Gold 200",
    ) = FilmRollSummary(
        id = id,
        brand = brand,
        model = model,
        format = "135",
        iso = 200,
        filmType = FilmType.COLOR_NEGATIVE,
        cover = FilmCover.GOLD_200,
        nominalFrames = 36,
        status = status,
        loadedAt = null,
        sentAt = null,
        returnedAt = null,
        photoCount = 0,
    )

    private val rolls = listOf(
        roll(1, RollStatus.NOT_STARTED),
        roll(2, RollStatus.SHOOTING),
        roll(3, RollStatus.SHOT),
        roll(4, RollStatus.RETURNED),
        roll(5, RollStatus.RETURNED),
    )

    @Test
    fun `拍摄中包含未开始、拍摄中、已拍完`() {
        val result = filmRollsMatching(rolls, RollListFilter.SHOOTING)
        assertEquals(listOf(1L, 2L, 3L), result.map { it.id })
    }

    @Test
    fun `已冲洗只含冲洗完成`() {
        val result = filmRollsMatching(rolls, RollListFilter.DEVELOPED)
        assertEquals(listOf(4L, 5L), result.map { it.id })
    }

    @Test
    fun `全部保持原顺序`() {
        assertEquals(rolls, filmRollsMatching(rolls, RollListFilter.ALL))
    }

    @Test
    fun `计数一次算完四个桶`() {
        assertEquals(
            RollCounts(all = 5, shooting = 3, developing = 0, developed = 2),
            countFilmRolls(rolls),
        )
        assertEquals(
            RollCounts(all = 0, shooting = 0, developing = 0, developed = 0),
            countFilmRolls(emptyList()),
        )
    }

    @Test
    fun `四个桶完整覆盖五态`() {
        // D43 时代这条断言是「全部 = 拍摄中 + 已冲洗」，且 DEVELOPING 落在桶外——
        // 那是当时没有写链路能产出该状态而故意留的缺口。D47 补上第四桶之后，
        // 它变成恒等式：任一状态的卷都能在某一桶里找到，不会"点遍所有 chip 都看不到"
        val withDeveloping = rolls + roll(6, RollStatus.DEVELOPING)
        val counts = countFilmRolls(withDeveloping)
        assertEquals(counts.all, counts.shooting + counts.developing + counts.developed)
    }

    @Test
    fun `冲洗中只进冲洗中桶`() {
        val developing = rolls + roll(6, RollStatus.DEVELOPING)
        assertEquals(listOf(6L), filmRollsMatching(developing, RollListFilter.DEVELOPING).map { it.id })
        assertTrue(filmRollsMatching(developing, RollListFilter.SHOOTING).none { it.id == 6L })
        assertTrue(filmRollsMatching(developing, RollListFilter.DEVELOPED).none { it.id == 6L })
        // 全部里当然还在——「冲洗中」不是隐藏，只是有自己的桶
        assertEquals(6, filmRollsMatching(developing, RollListFilter.ALL).size)
    }

    @Test
    fun `名字不重复拼品牌`() {
        // 用户手打型号时经常把品牌一起写进去
        val duplicated = roll(7, RollStatus.SHOT, brand = "Kodak", model = "Kodak Gold 200")
        assertEquals("Kodak Gold 200", duplicated.displayName)
    }

    @Test
    fun `名字在只有一个字段时只显示那一个`() {
        assertEquals("Gold 200", roll(8, RollStatus.SHOT, brand = "", model = "Gold 200").displayName)
        assertEquals("Kodak", roll(9, RollStatus.SHOT, brand = "Kodak", model = "").displayName)
    }

    @Test
    fun `名字两步都空时返回 null`() {
        assertNull(filmDisplayName(null, null))
        assertNull(filmDisplayName("  ", "   "))
    }

    @Test
    fun `名字忽略大小写判断重复`() {
        assertEquals("kodak Gold 200", filmDisplayName("Kodak", "kodak Gold 200"))
    }
}
