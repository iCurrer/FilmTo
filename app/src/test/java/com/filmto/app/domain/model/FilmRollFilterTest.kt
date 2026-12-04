package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 胶卷库的状态筛选与计数（D43）。
 *
 * 这几条规则写错的表现都是**"卷不见了"**：用户点了「已冲洗」看到空白，
 * 以为自己的卷被删了。而它极难在开发时被发现——手边只有两三卷，
 * 恰好都在同一个桶里时，三个 chip 怎么点都正常。
 *
 * 三组用例：
 * 1. 桶的归属（谁进「拍摄中」、谁进「已冲洗」）；
 * 2. 「全部 = 拍摄中 + 已冲洗」在当前可达状态下成立；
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
    fun `计数一次算完三个桶`() {
        assertEquals(RollCounts(all = 5, shooting = 3, developed = 2), countFilmRolls(rolls))
        assertEquals(RollCounts(all = 0, shooting = 0, developed = 0), countFilmRolls(emptyList()))
    }

    @Test
    fun `当前可达状态下全部等于两个桶之和`() {
        // 已知缺口：DEVELOPING 不属于任何桶（理由见 RollListFilter 的 KDoc），
        // 而当前没有任何写链路能产出它。真做了状态流转，这条断言会失败——
        // 那时要加第四个桶，而不是把 DEVELOPING 硬塞进「拍摄中」
        val counts = countFilmRolls(rolls)
        assertEquals(counts.all, counts.shooting + counts.developed)
    }

    @Test
    fun `冲洗中的卷只出现在全部里`() {
        val developing = rolls + roll(6, RollStatus.DEVELOPING)
        assertEquals(6, filmRollsMatching(developing, RollListFilter.ALL).size)
        assertTrue(filmRollsMatching(developing, RollListFilter.SHOOTING).none { it.id == 6L })
        assertTrue(filmRollsMatching(developing, RollListFilter.DEVELOPED).none { it.id == 6L })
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
