package com.filmto.app.core.ui.layout

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 旋转网格几何的单元测试。
 *
 * 这些断言守的是一条只有图标比例出错时才会暴露、而且**只在特定机型上暴露**的缺陷：
 * 内层网格不够大 → 旋转后四角露出背景空白，看起来像内容被斜切掉。
 * 靠 Preview 肉眼核对不可靠（Preview 的设备尺寸是自己选的），所以用数学证。
 */
class RotatedGridGeometryTest {

    /** 覆盖常见比例：Pixel 6、一加 13、iPhone 风格窄屏、折叠屏展开、以及近方形。 */
    private val viewports = listOf(
        393f to 700f,
        411f to 760f,
        360f to 640f,
        800f to 600f,
        600f to 600f,
    )

    private val angles = listOf(-8f, 8f, -12f, 3f)

    @Test
    fun `零角度时不放大也不加内边距`() {
        val geometry = computeRotatedGridGeometry(393f, 700f, 0f)

        assertEquals(393f, geometry.widthDp, TOLERANCE)
        assertEquals(700f, geometry.heightDp, TOLERANCE)
        assertEquals(0f, geometry.horizontalInsetDp, TOLERANCE)
        assertEquals(0f, geometry.verticalInsetDp, TOLERANCE)
        assertFalse(geometry.isRotated)
    }

    @Test
    fun `无限约束回退为正交版式而不是算出 NaN`() {
        listOf(
            Float.POSITIVE_INFINITY to 700f,
            393f to Float.POSITIVE_INFINITY,
            0f to 700f,
            393f to 0f,
        ).forEach { (width, height) ->
            val geometry = computeRotatedGridGeometry(width, height, -8f)
            assertFalse("w=$width h=$height 应回退", geometry.isRotated)
            assertEquals(0f, geometry.horizontalInsetDp, TOLERANCE)
        }
    }

    @Test
    fun `旋转后网格必须完整覆盖视口四角`() {
        viewports.forEach { (viewportWidth, viewportHeight) ->
            angles.forEach { angle ->
                val geometry = computeRotatedGridGeometry(viewportWidth, viewportHeight, angle)

                // 视口四角映射回网格自身坐标系，必须全部落在 [0, width] × [0, height] 内。
                // 只要有一个角跑出去，那个角在真机上就是一块背景空白。
                corners(viewportWidth, viewportHeight).forEach { (screenX, screenY) ->
                    val local = toGridLocal(
                        screenX = screenX,
                        screenY = screenY,
                        viewportWidth = viewportWidth,
                        viewportHeight = viewportHeight,
                        geometry = geometry,
                        angleDegrees = angle,
                    )
                    val label = "${viewportWidth}x$viewportHeight @ ${angle}° 角($screenX,$screenY)"
                    assertTrue("$label 左越界 x=${local.first}", local.first >= -TOLERANCE)
                    assertTrue("$label 右越界 x=${local.first}", local.first <= geometry.widthDp + TOLERANCE)
                    assertTrue("$label 上越界 y=${local.second}", local.second >= -TOLERANCE)
                    assertTrue("$label 下越界 y=${local.second}", local.second <= geometry.heightDp + TOLERANCE)
                }
            }
        }
    }

    @Test
    fun `旋转不得改变可用内容宽度`() {
        viewports.forEach { (viewportWidth, viewportHeight) ->
            angles.forEach { angle ->
                val geometry = computeRotatedGridGeometry(viewportWidth, viewportHeight, angle)
                val availableWidth = geometry.widthDp - 2f * geometry.horizontalInsetDp
                // 列宽一旦被悄悄放大，一屏就少看到一张卡片，而且是无声的
                assertEquals(
                    "viewport ${viewportWidth}x$viewportHeight @ ${angle}°",
                    viewportWidth,
                    availableWidth,
                    TOLERANCE,
                )
            }
        }
    }

    @Test
    fun `角度越大越需要放大内层`() {
        val small = computeRotatedGridGeometry(393f, 700f, -3f)
        val large = computeRotatedGridGeometry(393f, 700f, -12f)
        assertTrue(small.widthDp < large.widthDp)
        assertTrue(small.heightDp < large.heightDp)
    }

    private fun corners(width: Float, height: Float) = listOf(
        0f to 0f,
        width to 0f,
        0f to height,
        width to height,
    )

    /**
     * 屏幕坐标 → 网格自身坐标。
     *
     * Compose 的 `rotationZ` 正值是顺时针（屏幕 y 轴向下），所以正向变换是
     * `R(θ) = [[cosθ, −sinθ], [sinθ, cosθ]]`，反向就是 `R(−θ)`。
     */
    private fun toGridLocal(
        screenX: Float,
        screenY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        geometry: RotatedGridGeometry,
        angleDegrees: Float,
    ): Pair<Float, Float> {
        val radians = Math.toRadians(angleDegrees.toDouble())
        val cosT = cos(radians).toFloat()
        val sinT = sin(radians).toFloat()

        // 相对视口中心的偏移
        val dx = screenX - viewportWidth / 2f
        val dy = screenY - viewportHeight / 2f

        // R(−θ) · d
        val rotatedX = cosT * dx + sinT * dy
        val rotatedY = -sinT * dx + cosT * dy

        return (geometry.widthDp / 2f + rotatedX) to (geometry.heightDp / 2f + rotatedY)
    }

    private companion object {
        /**
         * 0.5dp 而不是 1e-6：包围盒是「刚好贴合」的紧约束，四角数学上正好落在边界上，
         * 浮点误差会让它落在 -1e-5 这种位置。容差只用来吸收这个误差，不能放太宽，
         * 否则漏检真的越界。
         */
        const val TOLERANCE = 0.5f
    }
}
