package com.filmto.app.core.ui.layout

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 卡片散落姿态的单元测试（D24）。
 *
 * 这些断言守的是三类"只有滚动起来才会发现"的缺陷：
 * 1. **稳定性**：同一张照片的角度必须永远相同。若角度依赖下标或随机数，
 *    数据增删或重组时照片会自己跳一下——Preview 里看不出来，真机上很显眼。
 * 2. **不撞图**：旋转外扩量必须 ≥ 实际外扩，否则相邻卡片的角部相压。
 *    这个只在特定宽高比 + 特定角度下出现，靠肉眼核对不可靠。
 * 3. **不重复**：相邻 id 不能落在同一倾角档，否则瀑布流会出现"同列同向"的整齐感，
 *    又退回被否掉的旧观感。
 */
class CardScatterTest {

    /** 覆盖 360dp 小屏、411dp 主流、折叠屏单列宽度。 */
    private val columnWidths = listOf(160f, 174f, 191f, 280f)

    /** 覆盖卡片宽高比：长竖幅、3:4、4:5、方图、横幅。 */
    private val aspectRatios = listOf(0.66f, 0.75f, 0.8f, 1f, 1.4f)

    private fun cardHeight(columnWidth: Float, aspectRatio: Float) = columnWidth / aspectRatio

    @Test
    fun `同一张照片的姿态是稳定且可复现的`() {
        columnWidths.forEach { width ->
            aspectRatios.forEach { ratio ->
                val height = cardHeight(width, ratio)
                repeat(50) { id ->
                    val first = computeCardScatter(id.toLong(), width, height)
                    val second = computeCardScatter(id.toLong(), width, height)
                    assertEquals(first, second)
                }
            }
        }
    }

    @Test
    fun `倾角不超出正负四度半且是 1_5 度的整数倍`() {
        columnWidths.forEach { width ->
            val height = cardHeight(width, 0.75f)
            (0L..500L).forEach { id ->
                val tilt = computeCardScatter(id, width, height).tiltDegrees
                assertTrue("倾角越界：$id → $tilt", abs(tilt) <= 4.5f)
                // 1.5 的整数倍：除以 1.5 之后必须接近整数
                val steps = tilt / 1.5f
                assertTrue("倾角不是档位的整数倍：$tilt", abs(steps - Math.round(steps)) < 1e-4f)
            }
        }
    }

    @Test
    fun `相邻 id 不会落在同一倾角档`() {
        val tiltOf = { id: Long -> computeCardScatter(id, 174f, 232f).tiltDegrees }
        (0L..200L).forEach { id ->
            assertTrue("相邻 id 倾角相同：id=$id", tiltOf(id) != tiltOf(id + 1))
        }
    }

    @Test
    fun `预留空间覆盖旋转后的真实外扩`() {
        columnWidths.forEach { width ->
            aspectRatios.forEach { ratio ->
                val height = cardHeight(width, ratio)
                (0L..120L).forEach { id ->
                    val scatter = computeCardScatter(id, width, height)
                    val radians = Math.toRadians(scatter.tiltDegrees.toDouble())
                    val sinAbs = abs(kotlin.math.sin(radians)).toFloat()
                    val cosAbs = abs(kotlin.math.cos(radians)).toFloat()

                    // 用「实际卡片宽度」再算一次外扩：卡片宽 = 列宽 − 2×inset，
                    // 这个值必须 ≤ 预留的 inset，否则角部会压到邻卡
                    val actualWidth = width - scatter.horizontalInsetDp * 2f
                    val rotatedWidth = actualWidth * cosAbs + height * sinAbs
                    val neededHorizontal = (rotatedWidth - actualWidth) / 2f
                    assertTrue(
                        "水平预留不足：id=$id angle=${scatter.tiltDegrees}",
                        scatter.horizontalInsetDp >= neededHorizontal,
                    )

                    val rotatedHeight = actualWidth * sinAbs + height * cosAbs
                    val neededVertical = (rotatedHeight - height) / 2f
                    assertTrue(
                        "垂直预留不足：id=$id angle=${scatter.tiltDegrees}",
                        scatter.verticalInsetDp >= neededVertical,
                    )
                }
            }
        }
    }

    @Test
    fun `垂直错位落在 0 到 6dp`() {
        (0L..300L).forEach { id ->
            val jitter = computeCardScatter(id, 174f, 232f).topJitterDp
            assertTrue("错位越界：$id → $jitter", jitter >= 0f && jitter <= 6f)
        }
    }

    @Test
    fun `退化约束时不旋转也不预留`() {
        listOf(
            computeCardScatter(1L, 0f, 200f),
            computeCardScatter(1L, 174f, 0f),
            computeCardScatter(1L, Float.NaN, 200f),
            computeCardScatter(1L, 174f, Float.POSITIVE_INFINITY),
        ).forEach { scatter ->
            assertEquals(0f, scatter.tiltDegrees, 1e-6f)
            assertEquals(0f, scatter.horizontalInsetDp, 1e-6f)
            assertEquals(0f, scatter.verticalInsetDp, 1e-6f)
        }
    }
}
