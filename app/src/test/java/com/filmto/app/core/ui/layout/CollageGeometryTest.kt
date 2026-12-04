package com.filmto.app.core.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 单张落位计算的验证（D32）。
 *
 * 这里刻意不去测「好不好看」——那只有真机能判断。
 * 测的是四条一旦破了就会出线上事故的性质：
 * 包围盒宽守恒（压边预算才作数）、原画幅不被改写、倾角稳定且可区分、坏数据不崩。
 */
class CollageGeometryTest {

    private val boxWidth = 160f

    // ------------------------------------------------------------------
    // 包围盒反解
    // ------------------------------------------------------------------

    @Test
    fun `旋转后包围盒宽严格等于分配宽度`() {
        // 几何层用这个宽度做列距预算，它一旦不守恒，相邻单元就会意外相撞
        for (aspect in listOf(1.5f, 1f, 0.75f, 0.37f)) {
            val slot = computeSoloCard(CollagePhoto(7L, aspect), boxWidth)
            assertEquals(
                "aspect=$aspect 的包围盒宽没守住分配值",
                boxWidth,
                slot.rotatedWidthDp,
                0.02f,
            )
        }
    }

    @Test
    fun `原画幅不被吸附改写`() {
        // D26：3:2 的横片必须还是 3:2。任何「凑整齐」的比例吸附都等于裁切
        val slot = computeSoloCard(CollagePhoto(11L, 1.5f), boxWidth)
        assertEquals(1.5f, slot.widthDp / slot.heightDp, 0.01f)
    }

    @Test
    fun `旋转后包围盒高随画幅变化且都是正数`() {
        val landscape = computeSoloCard(CollagePhoto(1L, 2.4f), boxWidth)
        val portrait = computeSoloCard(CollagePhoto(1L, 0.5f), boxWidth)

        assertTrue(portrait.rotatedHeightDp > landscape.rotatedHeightDp)
        listOf(landscape, portrait).forEach {
            assertTrue(it.rotatedHeightDp.isFinite() && it.rotatedHeightDp > 0f)
            assertTrue(it.widthDp.isFinite() && it.widthDp > 0f)
            assertTrue(it.heightDp.isFinite() && it.heightDp > 0f)
        }
    }

    @Test
    fun `有倾角时卡片比包围盒窄，这是反解的代价而不是 bug`() {
        // 反解公式：卡宽 = 包围盒宽 / (|cosθ| + |sinθ|/aspect)
        // 倾角非零时分母恒大于 1，所以卡宽必然小于包围盒宽
        val slot = computeSoloCard(CollagePhoto(3L, 0.75f), boxWidth)
        assertTrue(
            "卡宽 ${slot.widthDp} 不该大于包围盒宽 $boxWidth",
            slot.widthDp <= boxWidth + 0.01f,
        )
        assertTrue(
            "倾角 ${slot.rotationDegrees}° 非零时卡宽应当明显小于包围盒宽",
            slot.widthDp < boxWidth - 1f,
        )
    }

    // ------------------------------------------------------------------
    // 坏数据
    // ------------------------------------------------------------------

    @Test
    fun `坏比例回退到 3 比 4 而不是算出零或 NaN`() {
        for (bad in listOf(0f, -2f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val slot = computeSoloCard(CollagePhoto(5L, bad), boxWidth)
            assertTrue("aspect=$bad 算出了非有限的宽", slot.widthDp.isFinite() && slot.widthDp > 0f)
            assertTrue("aspect=$bad 算出了非有限的高", slot.heightDp.isFinite() && slot.heightDp > 0f)
            // 回退值是 0.75
            assertEquals(0.75f, slot.widthDp / slot.heightDp, 0.01f)
        }
    }

    @Test
    fun `坏宽度回退而不崩`() {
        for (bad in listOf(0f, -100f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val slot = computeSoloCard(CollagePhoto(5L, 1.5f), bad)
            assertTrue("宽度=$bad 算出了非有限值", slot.widthDp.isFinite() && slot.widthDp > 0f)
        }
    }

    // ------------------------------------------------------------------
    // 倾角
    // ------------------------------------------------------------------

    @Test
    fun `倾角落在正负四点八度内且是一点二度的整数倍`() {
        // 低于 2° 看不出来等于白转；高于 5° 卡片上的小字明显歪
        val allowed = (-4..4).map { it * 1.2f }
        for (id in 1L..60L) {
            val tilt = computeSoloCard(CollagePhoto(id, 0.75f), boxWidth).rotationDegrees
            assertTrue("照片 $id 的倾角 $tilt 越界", tilt >= -4.8f && tilt <= 4.8f)
            assertTrue(
                "照片 $id 的倾角 $tilt 不是 1.2° 的整数倍",
                allowed.any { kotlin.math.abs(it - tilt) < 0.001f },
            )
        }
    }

    @Test
    fun `同一张照片反复计算结果完全一致`() {
        // 依赖随机数会在重组时抖动，照片会「自己转起来」
        val first = computeSoloCard(CollagePhoto(42L, 0.75f, slotSeed = 9), boxWidth)
        repeat(20) {
            val again = computeSoloCard(CollagePhoto(42L, 0.75f, slotSeed = 9), boxWidth)
            assertEquals(first.rotationDegrees, again.rotationDegrees, 0f)
            assertEquals(first.widthDp, again.widthDp, 0f)
        }
    }

    @Test
    fun `同一张照片换槽位后倾角改变`() {
        // 无界模式会让同一张照片出现多次；倾角若只依赖 id，每次出现姿态完全相同，
        // 重复感一眼看穿
        val tilts = (0 until 24).map { seed ->
            computeSoloCard(CollagePhoto(7L, 0.75f, slotSeed = seed), boxWidth).rotationDegrees
        }.toSet()
        assertTrue("同一张照片在 24 个槽位里只有 ${tilts.size} 种倾角", tilts.size >= 4)
    }

    @Test
    fun `相邻 id 的倾角不会被排成等差阶梯`() {
        // 曾经用「乘以奇数再取模」，对连续 id 恒等于固定步长，
        // 16 张照片连着看就是一条斜着一路歪下去的表格
        val buckets = (1L..16L).map {
            computeSoloCard(CollagePhoto(it, 0.75f), boxWidth).rotationDegrees
        }
        val steps = buckets.zipWithNext { a, b -> b - a }.toSet()
        assertTrue("连续 16 张的倾角差值只有 ${steps.size} 种，读起来是等差数列", steps.size >= 3)
    }
}
