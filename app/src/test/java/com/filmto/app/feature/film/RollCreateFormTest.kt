package com.filmto.app.feature.film

import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.PresetFilmStocks
import com.filmto.app.domain.model.RollLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 建卷页表单的纯函数（D41 立项，D42 随「选型号驱动」重写）。
 *
 * 三条链路各自有一个容易出错的地方：
 *
 * 1. **张数边界**：1–120 是 `CreateFilmRollUseCase` 的硬约束。步进器不能把用户带到 0 或 121
 *    ——那不是"提示一下"的问题，是提交时直接报错、而按钮看起来明明可点。
 * 2. **换型号时的张数**：新型号的标称值才是起点。沿用上一卷改过的 24 张，
 *    用户会建出一卷"Gold 200 · 24 张"，而 135 的 Gold 是 36 张装。
 * 3. **`hasInput`**：它决定返回时要不要弹「放弃这卷？」。判据是"与当前默认值不同"
 *    而不是"与空白表单不同"——这一页天生有默认值（Gold 200 / 今天 / 36 张），
 *    拿空白表单比永远是 true，用户一进来就返回也会被拦。
 *
 * 这些都能在纯 JVM 上验证，不需要 Room，也不需要 ViewModel。
 */
class RollCreateFormTest {

    private val gold = PresetFilmStocks.all.first { it.key == "kodak-gold-200" }

    @Test
    fun `默认表单没有输入过`() {
        assertFalse(RollCreateForm().hasInput)
    }

    @Test
    fun `默认型号是 Kodak Gold 200`() {
        // 默认值存在的意义是"多数人不用改"：Gold 200 是国内最容易买到的第一卷彩负
        assertEquals(gold, RollCreateForm().stock)
        assertEquals("Kodak Gold 200", RollCreateForm().stock?.displayName)
    }

    @Test
    fun `默认张数取型号的标称值`() {
        assertEquals(gold.defaultFrameCount, RollCreateForm().frames)
        assertEquals(RollLimits.DEFAULT_FRAMES, RollCreateForm().frames)
    }

    @Test
    fun `加一张生效`() {
        assertEquals(37, RollCreateForm().framesStepped(1).frames)
    }

    @Test
    fun `减一张生效`() {
        assertEquals(35, RollCreateForm().framesStepped(-1).frames)
    }

    @Test
    fun `下限不可突破`() {
        assertEquals(
            RollLimits.FRAMES_RANGE.first,
            RollCreateForm(frames = 1).framesStepped(-1).frames,
        )
    }

    @Test
    fun `上限不可突破`() {
        assertEquals(
            RollLimits.FRAMES_RANGE.last,
            RollCreateForm(frames = 120).framesStepped(1).frames,
        )
    }

    @Test
    fun `越界值被夹回边界`() {
        // 越界值不是假设出来的：旋屏恢复、将来的草稿导入都可能绕过步进器写进表单。
        // D42 之前这里还有一个"空串/非数字"分支，收成 Int 之后那条路已经不可达
        assertEquals(120, RollCreateForm(frames = 999).framesStepped(1).frames)
        assertEquals(1, RollCreateForm(frames = 0).framesStepped(-1).frames)
    }

    @Test
    fun `加减后算作有输入`() {
        assertTrue(RollCreateForm().framesStepped(1).hasInput)
    }

    @Test
    fun `加减回到默认值等于没填过`() {
        // 用户点了一下 + 又点回 -，不该被问「放弃这卷？」
        assertFalse(RollCreateForm().framesStepped(1).framesStepped(-1).hasInput)
    }

    @Test
    fun `换型号把张数重置为该型号标称值`() {
        val portra = PresetFilmStocks.all.first { it.key == "kodak-portra-400" }
        val form = RollCreateForm().framesStepped(-12).withStock(portra)

        assertEquals(portra, form.stock)
        assertEquals(portra.defaultFrameCount, form.frames)
    }

    @Test
    fun `换型号不动相机日期备注`() {
        // 用户很可能连着建同一批买来的两卷，换型号只该改型号相关的东西
        val portra = PresetFilmStocks.all.first { it.key == "kodak-portra-400" }
        val form = RollCreateForm(
            cameraId = 7L,
            loadedAt = 1_700_000_000_000L,
            developedAt = 1_700_100_000_000L,
            note = "第一卷",
        ).withStock(portra)

        assertEquals(7L, form.cameraId)
        assertEquals(1_700_000_000_000L, form.loadedAt)
        assertEquals(1_700_100_000_000L, form.developedAt)
        assertEquals("第一卷", form.note)
    }

    @Test
    fun `选回默认型号不算输入`() {
        val other = PresetFilmStocks.all.first { it.key == "fujifilm-400" }
        assertFalse(RollCreateForm().withStock(other).withStock(gold).hasInput)
    }

    @Test
    fun `相机与冲洗日期都算输入`() {
        assertTrue(RollCreateForm(cameraId = 1L).hasInput)
        assertTrue(RollCreateForm(developedAt = 1_700_000_000_000L).hasInput)
        assertTrue(RollCreateForm(note = "x").hasInput)
    }

    @Test
    fun `只有空白的备注不算输入`() {
        assertFalse(RollCreateForm(note = "   ").hasInput)
    }

    @Test
    fun `提交后可以创建`() {
        assertTrue(RollCreateForm().canSubmit)
        // 型号列表还没加载出来时 stock 为 null，此时不能提交：
        // 提交会落一个品牌型号都为空的卷，那是数据而不是"用户的选择"
        assertFalse(RollCreateForm(stock = null).canSubmit)
    }

    @Test
    fun `草稿把型号属性原样带过去`() {
        val portra = PresetFilmStocks.all.first { it.key == "kodak-portra-400" }
        val draft = RollCreateForm(
            stock = portra,
            frames = 24,
            cameraId = 3L,
            loadedAt = 100L,
            developedAt = 200L,
            note = "  随手记  ",
        ).toDraft()

        assertEquals("Kodak", draft.brand)
        assertEquals("Portra 400", draft.model)
        assertEquals("400", draft.iso)
        assertEquals("135", draft.format)
        assertEquals("24", draft.nominalFrames)
        assertEquals(FilmType.COLOR_NEGATIVE, draft.filmType)
        assertEquals(portra.cover, draft.cover)
        assertEquals(3L, draft.cameraId)
        assertEquals(100L, draft.loadedAt)
        assertEquals(200L, draft.developedAt)
        // 备注的 trim 在 UseCase 里做，表单原样搬运
        assertEquals("  随手记  ", draft.note)
    }

    @Test
    fun `没有型号时草稿的品牌型号为空`() {
        // 界面挡住了这条路（canSubmit=false），但 toDraft 不能因此抛异常：
        // 它只是映射，判断该不该提交是上层的事
        val draft = RollCreateForm(stock = null).toDraft()
        assertEquals("", draft.brand)
        assertEquals("", draft.model)
        assertEquals("", draft.iso)
        assertEquals(FilmType.UNKNOWN, draft.filmType)
        assertNull(draft.cover)
    }
}
