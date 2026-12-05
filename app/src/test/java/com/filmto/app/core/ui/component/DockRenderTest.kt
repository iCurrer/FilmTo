package com.filmto.app.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filmto.app.core.ui.navigation.AppTab
import com.filmto.app.core.ui.theme.FilmtoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Dock 的实际绘制（D52）。
 *
 * ## 为什么这条测试必须存在
 *
 * Dock 在一天里连着出了两次**只有真机才看得见**的绘制缺陷：
 *
 * 1. `DockInnerShadowOverlay` 铺满矩形而外层没 `clip` → 胶囊外面露出**黑色直角**；
 * 2. 只有首页注册了 `hazeSource`，「更多」页漏了 → 那个页面上的小胶囊采到空状态。
 *
 * 两者都不是逻辑错：`DockRoutesTest` 那种纯函数测试抓不到，代码审查也连漏两次。
 * 所以这里引 Robolectric 的 `nativeGraphics`，**真的把 Composable 画成位图**再按像素断言：
 *
 * - 四个角必须是页面底色（**没有黑色矩形**）；
 * - Dock 中心必须与页面底色不同（Dock 确实画出来了，否则上一条会假绿）；
 * - 整张图里不出现成片的深色（内阴影最深只有 12%，不该出现黑块）。
 *
 * ## 它做不到什么
 *
 * 不验证玻璃（小胶囊的 Haze 在 Robolectric 上走 fallback）、不验证阴阳的**观感**、
 * 不验证投影柔和度。它只守「形状对、没有色块跑出来」这条底线。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class DockRenderTest {

    @get:Rule
    val compose = createComposeRule()

    /** 页面底色 = 主题里的 CanvasWhite。用纯色避免把"照片暗部"误判成黑块。 */
    private val pageColor = Color(0xFFFAFAFA)

    /** Dock 在测试布局里的位置：底部、左右 16dp、下 40dp。 */
    private val horizontalPaddingDp = 16f
    private val bottomPaddingDp = 40f

    private lateinit var bitmap: android.graphics.Bitmap

    private fun renderDock(selected: AppTab = AppTab.HOME) {
        compose.setContent {
            FilmtoTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(pageColor),
                ) {
                    FilmtoDock(
                        selected = selected,
                        onSelect = {},
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(
                                start = horizontalPaddingDp.dp,
                                end = horizontalPaddingDp.dp,
                                bottom = bottomPaddingDp.dp,
                            ),
                    )
                }
            }
        }
        compose.waitForIdle()
        bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
    }

    /** dp → 像素。测试用 xhdpi，密度固定为 2。 */
    private fun dpToPx(dp: Float): Int = (dp * 2).toInt()

    private fun luma(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    @Test
    fun `胶囊四角是页面底色而不是黑色矩形`() {
        renderDock()

        val left = dpToPx(horizontalPaddingDp)
        val right = bitmap.width - left
        val top = bitmap.height - dpToPx(bottomPaddingDp) - dpToPx(DockHeight.value)
        val bottom = bitmap.height - dpToPx(bottomPaddingDp)

        // 采样点落在 Dock 矩形的四个角**内侧 3px**：
        // 50% 圆角在那里已经是页面底色；如果是"黑色矩形"，那里会是黑的
        val corners = listOf(
            Triple("左上", left + 3, top + 3),
            Triple("右上", right - 4, top + 3),
            Triple("左下", left + 3, bottom - 4),
            Triple("右下", right - 4, bottom - 4),
        )

        corners.forEach { (name, x, y) ->
            val actual = luma(bitmap.getPixel(x, y))
            val expected = luma(pageColor.toArgb())
            assertTrue(
                "$name 角($x,$y) luma=$actual，页面底色 luma=$expected：" +
                    "胶囊外面有色块（黑矩形缺陷回来了）",
                kotlin.math.abs(actual - expected) <= 6,
            )
        }
    }

    @Test
    fun `Dock 本体确实被画出来了`() {
        // 对照组：如果连 Dock 都没画，"没有黑块"会假绿
        renderDock()

        val centerY = bitmap.height - dpToPx(bottomPaddingDp) - dpToPx(DockHeight.value) / 2
        val dockPixel = luma(bitmap.getPixel(bitmap.width / 2, centerY))
        val pagePixel = luma(bitmap.getPixel(bitmap.width / 2, bitmap.height / 3))

        assertNotEquals("Dock 中心与页面底色相同，说明 Dock 没画出来", pagePixel, dockPixel)
    }

    /**
     * 沿 Dock 的中轴线从上往下扫一遍，返回每个 y 的 luma。
     *
     * 用它做两件事：找"顶部有没有一条比底色更暗的带"，以及量"本体与页面差多少"。
     */
    private fun verticalProfile(x: Int, fromY: Int, toY: Int): List<Int> =
        (fromY..toY).map { y -> luma(bitmap.getPixel(x, y)) }

    private fun dockTop(): Int =
        bitmap.height - dpToPx(bottomPaddingDp) - dpToPx(DockHeight.value)

    private fun dockBottom(): Int = bitmap.height - dpToPx(bottomPaddingDp)

    @Test
    fun `大胶囊上方没有暗带`() {
        // 主人报「大胶囊上方区域还是有一条黑色阴影」。
        // 判据：Dock 上沿**上方** 24dp 的范围内，任何一点的 luma 都不该比页面底色更暗
        // 超过 8（允许光晕造成的一点点自然变暗，但不允许"一条带"）
        renderDock()

        val x = bitmap.width / 2
        val top = dockTop()
        val pageLuma = luma(pageColor.toArgb())
        val scanFrom = (top - dpToPx(24f)).coerceAtLeast(0)

        val darkest = (scanFrom until top).minOf { y -> luma(bitmap.getPixel(x, y)) }
        assertTrue(
            "Dock 上方 24dp 内最暗 luma=$darkest，页面底色 luma=$pageLuma：" +
                "顶部有暗带（黑阴影缺陷回来了）",
            darkest >= pageLuma - 8,
        )
    }

    @Test
    fun `大胶囊本体与页面底色有明显区别`() {
        // 主人报「大胶囊总是和白色背景融为一体」。
        // 判据：本体中心与页面的 luma 差 ≥ 6（#FAFAFA=250、#F0F0F0=240，差 10）。
        // 这个阈值直接把"底色又变回 #F7F7F7"（差 3）挡在外面
        renderDock()

        val x = bitmap.width / 2
        val bodyLuma = luma(bitmap.getPixel(x, dockTop() + dpToPx(DockHeight.value) / 2))
        val pageLuma = luma(bitmap.getPixel(x, bitmap.height / 3))

        assertTrue(
            "本体 luma=$bodyLuma 与页面 luma=$pageLuma 太接近：Dock 会与背景融为一体",
            pageLuma - bodyLuma >= 6,
        )
    }

    @Test
    fun `选中胶囊与 Dock 本体有可辨的亮度差`() {
        // 真机验收 D51 的教训：这一条以前没有，于是"胶囊内 242 / 本体 241"能过关。
        //
        // 现在选中胶囊是 clear 玻璃（白霜 25%）+ 白色 rim 描边。
        // 没有 Haze 采样源时走 SelectionFallback `#F4F4F4`，所以这里量的是
        // **降级态**：它必须与本体 `#F0F0F0` 有 ≥ 8 的 luma 差
        // （#F4F4F4 对 #F0F0F0 是 244 vs 240 —— 刚好过线；若白霜再调低就会红）
        renderDock()

        val centerY = dockTop() + dpToPx(DockHeight.value) / 2
        val bodyLuma = luma(bitmap.getPixel(bitmap.width - dpToPx(30f), centerY))

        // 沿选中胶囊的水平中线段扫一遍，取**最亮**的点。
        //
        // 为什么要取最亮而不是取填充色：实测填充（`#F4F4F4`）与本体（`#F0F0F0`）
        // 只差 luma 4——**"选中"的信号不在填充上，在那一圈 1dp 白描边上**（255）。
        // 把断言写成"取填充色要比本体亮 8"是错的，那会逼着把玻璃调成不透明白块。
        val scanFrom = dpToPx(horizontalPaddingDp)
        val scanTo = dpToPx(horizontalPaddingDp + 120f)
        val brightest = (scanFrom until scanTo).maxOf { x -> luma(bitmap.getPixel(x, centerY)) }

        assertTrue(
            "选中胶囊内侧最亮 luma=$brightest 与 Dock 本体 luma=$bodyLuma 差太小：" +
                "看不出哪一格被选中（描边丢了，或玻璃填充被改成了与本体同色）",
            brightest - bodyLuma >= 8,
        )
    }

    @Test
    fun `胶囊两端没有环形暗带`() {
        // 主人截图里左右两端各有一圈「圆形阴影」（实测 luma 194，页面 250）。
        // 根因是逐环 drawCircle 的 alpha 叠加 + inset 方向反了，浓度梯度颠倒。
        //
        // 判据：沿胶囊垂直中心，在**胶囊外侧**那一段（页面区域）取最暗点，
        // 不得比页面底色暗超过 4。1.092:1 的本体色阶只在胶囊内，
        // 外侧应该干净得像页面本身
        renderDock()

        val centerY = dockTop() + dpToPx(DockHeight.value) / 2
        val pageLuma = luma(pageColor.toArgb())
        val leftEdge = dpToPx(horizontalPaddingDp)

        // 左端外侧：从屏幕左边到胶囊左边界
        val leftDarkest = (0 until leftEdge).minOf { x -> luma(bitmap.getPixel(x, centerY)) }
        val rightEdge = bitmap.width - leftEdge
        val rightDarkest = (rightEdge until bitmap.width).minOf { x -> luma(bitmap.getPixel(x, centerY)) }

        assertTrue(
            "胶囊左侧最暗 luma=$leftDarkest（页面 $pageLuma）：两端有环形暗带",
            pageLuma - leftDarkest <= 4,
        )
        assertTrue(
            "胶囊右侧最暗 luma=$rightDarkest（页面 $pageLuma）：两端有环形暗带",
            pageLuma - rightDarkest <= 4,
        )
    }

    @Test
    fun `胶囊上方没有矩形色块`() {
        // 主人截图里 Dock 正上方有一块矩形阴影。根因是光晕层尺寸被外层 Box 撑开，
        // 一整块矩形都被涂了色（实测上方 24dp 全是 luma 237）。
        //
        // 判据：Dock 上沿**上方** 40dp 的整条带（不只是中轴线）都必须与页面底色一致。
        // 只查中轴线会漏掉"只在两侧出现"的情况
        renderDock()

        val pageLuma = luma(pageColor.toArgb())
        val top = dockTop()
        val from = (top - dpToPx(40f)).coerceAtLeast(0)

        var darkest = 255
        var darkestAt = 0 to 0
        for (y in from until top) {
            for (x in 0 until bitmap.width step 4) {
                val l = luma(bitmap.getPixel(x, y))
                if (l < darkest) {
                    darkest = l
                    darkestAt = x to y
                }
            }
        }

        assertTrue(
            "Dock 上方 40dp 内最暗 luma=$darkest 在 $darkestAt（页面 $pageLuma）：有矩形色块",
            pageLuma - darkest <= 4,
        )
    }

    @Test
    fun `整张图没有成片的深色块`() {
        renderDock()

        // 14x14 的窗口：单根文字笔画（1~2px）不会填满它，而成片的黑块会
        val window = 14
        var darkWindows = 0
        var y = 0
        while (y < bitmap.height - window) {
            var x = 0
            while (x < bitmap.width - window) {
                var darkPixels = 0
                for (dy in 0 until window) {
                    for (dx in 0 until window) {
                        if (luma(bitmap.getPixel(x + dx, y + dy)) < 40) darkPixels++
                    }
                }
                // 一半以上是深色 → 这是色块而不是笔画
                if (darkPixels > window * window / 2) darkWindows++
                x += window
            }
            y += window
        }

        assertEquals("有 $darkWindows 个区域是成片深色，胶囊外面漏出了黑块", 0, darkWindows)
    }
}

/** 本地副本，避免测试依赖 `androidx.core.graphics`。 */
private fun Color.toArgb(): Int =
    (alpha * 255).toInt().shl(24) or
        (red * 255).toInt().shl(16) or
        (green * 255).toInt().shl(8) or
        (blue * 255).toInt()
