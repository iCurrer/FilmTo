package com.filmto.app.core.ui.layout

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 斜向拼贴几何的单元测试（D25）。
 *
 * 这些断言守的都是「Preview 里看不出来、真机上才炸」的缺陷：
 * 1. **不越界**：照片的旋转包围盒必须完整落在可用宽度内，否则会被父容器裁掉一角。
 * 2. **不撞图**：同组两张的包围盒不得相交。这条一旦破了，视觉上是「照片叠在一起」，
 *    在某种屏幕宽度或某个角度下才会出现。
 * 3. **组高够用**：组高必须覆盖每张照片的包围盒底边，否则下一组会压上来。
 * 4. **稳定性**：倾角只由 photoId 决定。依赖下标或随机数会让滚动中的照片自己跳。
 * 5. **原画幅**：卡片比例必须等于原图比例。吸附到预设档位等于悄悄改画幅，
 *    再配上 Crop 就是实打实的裁切（D26）。
 */
class CollageGeometryTest {

    private val width = 349f

    private fun photos(vararg aspects: Float): List<CollagePhoto> =
        aspects.mapIndexed { index, aspect -> CollagePhoto(photoId = index + 1L, rawAspectRatio = aspect) }

    private fun group(index: Int, vararg aspects: Float): CollageGroup =
        computeCollageGroup(groupIndex = index, photos = photos(*aspects), availableWidthDp = width)

    @Test
    fun `包围盒始终落在可用宽度内`() {
        val aspects = floatArrayOf(0.42f, 0.66f, 0.75f, 0.8f, 1f, 1.2f, 1.5f, 2.4f, 0f, -1f)
        for (index in 0 until 32) {
            for (a in aspects) {
                for (b in aspects) {
                    val group = group(index, a, b)
                    group.slots.forEach { slot ->
                        assertTrue(
                            "group=$index a=$a b=$b x=${slot.xDp} < 0",
                            slot.xDp >= -0.01f,
                        )
                        assertTrue(
                            "group=$index a=$a b=$b 右边界=${slot.xDp + slot.rotatedWidthDp} > $width",
                            slot.xDp + slot.rotatedWidthDp <= width + 0.01f,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `同组两张的包围盒不相交`() {
        val aspects = floatArrayOf(0.42f, 0.75f, 0.8f, 1.5f, 2.4f)
        for (index in 0 until 32) {
            for (a in aspects) {
                for (b in aspects) {
                    val slots = group(index, a, b).slots
                    assertEquals(2, slots.size)
                    val left = slots[0]
                    val right = slots[1]
                    assertTrue(
                        "group=$index a=$a b=$b 左卡右边界=${left.xDp + left.rotatedWidthDp} 右卡左边界=${right.xDp}",
                        left.xDp + left.rotatedWidthDp <= right.xDp + 0.01f,
                    )
                }
            }
        }
    }

    @Test
    fun `组高覆盖所有照片的包围盒底边`() {
        val aspects = floatArrayOf(0.42f, 0.75f, 0.8f, 1.5f, 2.4f)
        for (index in 0 until 32) {
            for (a in aspects) {
                for (b in aspects) {
                    val group = group(index, a, b)
                    val bottom = group.slots.maxOf { it.yDp + it.rotatedHeightDp }
                    assertEquals(
                        "group=$index a=$a b=$b",
                        bottom.toDouble(),
                        group.heightDp.toDouble(),
                        0.01,
                    )
                    group.slots.forEach { slot ->
                        assertTrue("y 不得为负：group=$index y=${slot.yDp}", slot.yDp >= -0.01f)
                    }
                }
            }
        }
    }

    @Test
    fun `倾角只由照片 id 决定`() {
        // 同一张照片出现在不同组序号里，倾角必须一致——否则增删数据时照片会「换个角度」
        val single = listOf(CollagePhoto(photoId = 42L, rawAspectRatio = 0.75f))
        val tilts = (0 until 16).map { index ->
            computeCollageGroup(index, single, width).slots.single().rotationDegrees
        }
        assertEquals(1, tilts.distinct().size)

        // 不同 id 应当能取到不同档位，否则等于所有照片一个角度
        val spread = (1L..40L).map { id ->
            computeCollageGroup(0, listOf(CollagePhoto(id, 0.75f)), width)
                .slots.single().rotationDegrees
        }.distinct()
        assertTrue("倾角档位过于单一：$spread", spread.size >= 5)
        spread.forEach { tilt ->
            assertTrue("倾角越界：$tilt", abs(tilt) <= 4.8f + 0.001f)
        }
    }

    @Test
    fun `卡片比例等于原图比例`() {
        // 覆盖真实胶片画幅：XPan 的长条、120 的方形与 4:3、135 的 3:2
        val aspects = floatArrayOf(0.4f, 0.42f, 0.66f, 0.75f, 0.78f, 1f, 1.33f, 1.5f, 2f, 2.5f)

        for (index in 0 until 16) {
            for (a in aspects) {
                for (b in aspects) {
                    val slots = group(index, a, b).slots
                    assertEquals(
                        "原图 $a 被改写成了 ${slots[0].widthDp / slots[0].heightDp}（b=$b）",
                        a,
                        slots[0].widthDp / slots[0].heightDp,
                        0.005f,
                    )
                    assertEquals(
                        "原图 $b 被改写成了 ${slots[1].widthDp / slots[1].heightDp}（a=$a）",
                        b,
                        slots[1].widthDp / slots[1].heightDp,
                        0.005f,
                    )
                }
            }
        }
    }

    @Test
    fun `非法比例回退到 3比4 而不是算出零或 NaN`() {
        listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach { bad ->
            val slot = computeCollageGroup(
                groupIndex = 0,
                photos = listOf(CollagePhoto(photoId = 1L, rawAspectRatio = bad)),
                availableWidthDp = width,
            ).slots.single()
            assertEquals("bad=$bad", 0.75f, slot.widthDp / slot.heightDp, 0.005f)
        }
    }

    @Test
    fun `接缝与横向位置随组序滑动`() {
        // 若接缝固定，这 8 组的第一张左边界与宽度都会相同——那就还是两条竖直轨道
        val leftEdges = (0 until 8).map { index -> group(index, 0.75f, 0.8f).slots[0].xDp }
        val leftWidths = (0 until 8).map { index -> group(index, 0.75f, 0.8f).slots[0].rotatedWidthDp }

        assertTrue("左边界没有变化，说明没有横向漂移：$leftEdges", leftEdges.toSet().size >= 4)
        assertTrue("列宽没有变化，说明接缝是固定的：$leftWidths", leftWidths.toSet().size >= 3)
    }

    @Test
    fun `三角波在两个方向都到达极值`() {
        assertEquals(-1f, triangleWave(0, 8), 0.001f)
        assertEquals(0f, triangleWave(2, 8), 0.001f)
        assertEquals(1f, triangleWave(4, 8), 0.001f)
        assertEquals(-1f, triangleWave(8, 8), 0.001f)
        assertEquals(0f, triangleWave(0, 0), 0.001f)
    }

    @Test
    fun `退化约束不抛异常也不算出负数`() {
        val single = listOf(CollagePhoto(photoId = 7L, rawAspectRatio = 0.75f))
        listOf(0f, -100f, Float.NaN, Float.POSITIVE_INFINITY).forEach { badWidth ->
            val group = computeCollageGroup(groupIndex = 0, photos = single, availableWidthDp = badWidth)
            val slot = group.slots.single()
            assertTrue("width=$badWidth 卡片宽=${slot.widthDp}", slot.widthDp > 0f)
            assertTrue("width=$badWidth 卡片高=${slot.heightDp}", slot.heightDp > 0f)
            assertTrue("width=$badWidth 组高=${group.heightDp}", group.heightDp > 0f)
            assertTrue("width=$badWidth", slot.widthDp.isFinite() && slot.heightDp.isFinite())
        }

        // 空组必须给出 0 高，而不是 NaN
        assertEquals(0f, computeCollageGroup(0, emptyList(), width).heightDp, 0.001f)
    }

    @Test
    fun `单张照片不铺满整行`() {
        val slot = group(0, 0.75f).slots.single()
        assertTrue(
            "单张照片宽 ${slot.rotatedWidthDp} 超过可用宽一半：会像「这一组坏了」",
            slot.rotatedWidthDp < width * 0.6f,
        )
    }
}
