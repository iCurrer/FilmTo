package com.filmto.app.core.ui.layout

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 二维画布落位的单元测试（D27）。
 *
 * 这些断言守的是「拖起来才会发现」的问题：
 * 1. **不越界**：组必须完整落在画布内，否则拖到边缘会被裁掉一角。
 * 2. **不重叠**：同一行两组、相邻两行之间都不能相交——二维布局一旦重叠，
 *    只有拖到那个位置才能看见，Preview 里看不出来。
 * 3. **可拖动**：画布必须真的比视口宽，否则「左右随便拖」是假的。
 * 4. **惰性正确**：视口外的组不能返回（白组合），视口内的不能漏（留白）。
 */
class CollageCanvasTest {

    private val viewport = 360f

    private fun metrics(): CanvasMetrics = computeCanvasMetrics(viewport)

    /** 制造高低不一的组高，模拟真实照片墙（等高会让行间重叠的 bug 藏起来）。 */
    private fun heights(count: Int): List<Float> = List(count) { 220f + (it % 3) * 20f }

    @Test
    fun `所有组都落在画布内`() {
        val metrics = metrics()
        val list = heights(20)
        val layout = computeCanvasLayout(list, metrics)

        assertEquals(20, layout.placements.size)
        layout.placements.forEach { placement ->
            assertTrue("组 ${placement.index} 左越界：${placement.xDp}", placement.xDp >= -0.01f)
            assertTrue(
                "组 ${placement.index} 右越界：${placement.xDp + metrics.groupWidthDp} > ${metrics.canvasWidthDp}",
                placement.xDp + metrics.groupWidthDp <= metrics.canvasWidthDp + 0.01f,
            )
        }
    }

    @Test
    fun `同一行两组不重叠`() {
        val metrics = metrics()
        val layout = computeCanvasLayout(heights(10), metrics)

        layout.placements.groupBy { it.index / metrics.columns }.forEach { (row, placements) ->
            if (placements.size == 2) {
                val left = placements.minBy { it.xDp }
                val right = placements.maxBy { it.xDp }
                assertTrue(
                    "第 $row 行两列重叠：${left.xDp + metrics.groupWidthDp} > ${right.xDp}",
                    left.xDp + metrics.groupWidthDp <= right.xDp + 0.01f,
                )
            }
        }
    }

    @Test
    fun `行与行之间不重叠`() {
        val metrics = metrics()
        val list = heights(12)
        val layout = computeCanvasLayout(list, metrics)

        val rows = layout.placements
            .groupBy { it.index / metrics.columns }
            .toSortedMap()
            .values
            .toList()

        rows.zipWithNext().forEach { (upper, lower) ->
            val upperBottom = upper.maxOf { it.yDp + list[it.index] }
            val lowerTop = lower.minOf { it.yDp }
            assertTrue("行间距为负：$upperBottom > $lowerTop", upperBottom <= lowerTop + 0.01f)
        }
    }

    @Test
    fun `画布高覆盖所有组底边并含让位`() {
        val list = heights(9)
        val bottomPadding = 120f
        val layout = computeCanvasLayout(list, metrics(), bottomPaddingDp = bottomPadding)

        val lowest = layout.placements.maxOf { it.yDp + list[it.index] }
        assertTrue("画布高 ${layout.canvasHeightDp} 没盖住最低的组 $lowest", lowest <= layout.canvasHeightDp + 0.01f)
        assertTrue(
            "让位没算进去：${layout.canvasHeightDp} 应至少比 $lowest 多 $bottomPadding",
            layout.canvasHeightDp >= lowest + bottomPadding - 0.01f,
        )
    }

    @Test
    fun `空画布只保留让位高度`() {
        val layout = computeCanvasLayout(emptyList(), metrics(), bottomPaddingDp = 120f)
        assertTrue(layout.placements.isEmpty())
        assertEquals(120f, layout.canvasHeightDp, 0.001f)
    }

    @Test
    fun `画布明显宽于视口才谈得上左右拖`() {
        listOf(320f, 360f, 412f).forEach { width ->
            val metrics = computeCanvasMetrics(width)
            assertTrue(
                "视口 $width 下画布宽只有 ${metrics.canvasWidthDp}，左右拖不动",
                metrics.canvasWidthDp - width > 100f,
            )
        }
    }

    @Test
    fun `手机竖屏下组宽与单列版接近`() {
        // 单列版（D25）在 360dp 视口下组宽约 340dp；换成二维后照片不应缩水
        val metrics = computeCanvasMetrics(360f)
        assertEquals(345.6f, metrics.groupWidthDp, 1f)
        assertTrue("组宽缩水到 ${metrics.groupWidthDp}", metrics.groupWidthDp > 330f)
    }

    @Test
    fun `整行横向位置随行号变化`() {
        val metrics = metrics()
        val layout = computeCanvasLayout(heights(12), metrics)

        val leftEdges = (0 until 5).map { row ->
            layout.placements.first { it.index == row * metrics.columns }.xDp
        }
        assertTrue("行间没有横向摇摆，横向就还是直列：$leftEdges", leftEdges.toSet().size >= 3)
    }

    @Test
    fun `偏移为零时只返回视口附近的组`() {
        val list = heights(20)
        val layout = computeCanvasLayout(list, metrics())
        val visible = visibleGroupIndices(layout, list, 360f, 500f, 0f, 0f, 0f)

        assertTrue("首屏必须含第 0 组：$visible", visible.contains(0))
        assertTrue("首屏不该含很远的组：$visible", visible.none { it >= 8 })
        assertTrue("首屏不该空", visible.isNotEmpty())
    }

    @Test
    fun `向下拖动会换出新的组`() {
        val list = heights(20)
        val layout = computeCanvasLayout(list, metrics())
        val top = visibleGroupIndices(layout, list, 360f, 500f, 0f, 0f, 0f)
        val down = visibleGroupIndices(layout, list, 360f, 500f, 0f, -700f, 0f)

        assertNotEquals("垂直拖动没有换出新组，惰性失效", top, down)
        assertTrue("向下拖后可见组的最小索引没有推进：$down", down.min() > top.min())
    }

    @Test
    fun `向右拖动会换出右列`() {
        val list = heights(20)
        val layout = computeCanvasLayout(list, metrics())
        val left = visibleGroupIndices(layout, list, 360f, 500f, 0f, 0f, 0f)
        // 画布约 733dp，视口 360dp：往右拖到尽头能看到第二列
        val right = visibleGroupIndices(layout, list, 360f, 500f, -400f, 0f, 0f)

        assertTrue("左列：$left", left.contains(0))
        assertTrue("右列：$right", right.contains(1))
        assertFalse("拖到右侧后第 0 组应已移出视口：$right", right.contains(0))
    }

    @Test
    fun `预加载边距会扩大可见集合`() {
        val list = heights(20)
        val layout = computeCanvasLayout(list, metrics())
        val plain = visibleGroupIndices(layout, list, 360f, 500f, 0f, 0f, 0f)
        val withOverscan = visibleGroupIndices(layout, list, 360f, 500f, 0f, 0f, 420f)

        assertTrue(
            "预加载没有多组合任何组：$plain vs $withOverscan",
            withOverscan.size > plain.size,
        )
        assertTrue("预加载集合必须包含原集合", withOverscan.containsAll(plain))
    }

    @Test
    fun `退化视口不抛异常也不算出零尺寸`() {
        listOf(0f, -100f, Float.NaN, Float.POSITIVE_INFINITY).forEach { bad ->
            val metrics = computeCanvasMetrics(bad)
            val layout = computeCanvasLayout(heights(3), metrics)

            assertTrue("viewport=$bad 组宽=${metrics.groupWidthDp}", metrics.groupWidthDp > 0f)
            assertTrue("viewport=$bad 画布宽=${metrics.canvasWidthDp}", metrics.canvasWidthDp > 0f)
            assertTrue("viewport=$bad 画布高=${layout.canvasHeightDp}", layout.canvasHeightDp > 0f)
            assertTrue(
                "viewport=$bad 尺寸非有限",
                metrics.canvasWidthDp.isFinite() && layout.canvasHeightDp.isFinite(),
            )
        }
    }

    @Test
    fun `组宽夹在上下限内`() {
        // 极窄屏不能让组宽小到看不清，极宽屏不能变成两张巨幅海报
        listOf(200f, 360f, 2000f).forEach { width ->
            val groupWidth = computeCanvasMetrics(width).groupWidthDp
            assertTrue("视口 $width 组宽 $groupWidth 越界", abs(groupWidth) in 240f..420f)
        }
    }
}
