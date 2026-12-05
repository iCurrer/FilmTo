package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 照片详情页同卷帧条（D61）。
 *
 * 守三条契约：空帧不进入帧条、当前照片决定高亮位置、没有邻帧时整条不出现。
 * 具体渲染交给 Compose；这里只测纯函数，避免为了 UI 细节引入截图测试。
 */
class FilmstripTest {

    private fun cell(frameNo: Int, photoId: Long?) = FrameCell(
        frameNo = frameNo,
        photoId = photoId,
        thumbnailPath = null,
    )

    @Test
    fun `空格不进入帧条`() {
        val frames = listOf(
            cell(1, 10L),
            cell(2, null),
            cell(3, 30L),
            cell(4, 40L),
        )

        val strip = buildFilmstrip(frames, currentPhotoId = 30L)

        assertNotNull(strip)
        assertEquals(listOf(1, 3, 4), strip!!.frames.map { it.frameNo })
        assertEquals(1, strip.selectedIndex)
    }

    @Test
    fun `第一张没有上一张`() {
        val strip = buildFilmstrip(
            frames = listOf(cell(1, 10L), cell(2, 20L), cell(3, 30L)),
            currentPhotoId = 10L,
        )

        assertNotNull(strip)
        assertNull(strip!!.previousPhotoId)
        assertEquals(20L, strip.nextPhotoId)
    }

    @Test
    fun `最后一张没有下一张`() {
        val strip = buildFilmstrip(
            frames = listOf(cell(1, 10L), cell(2, 20L), cell(3, 30L)),
            currentPhotoId = 30L,
        )

        assertNotNull(strip)
        assertEquals(20L, strip!!.previousPhotoId)
        assertNull(strip.nextPhotoId)
    }

    @Test
    fun `当前照片不在帧上时返回 null`() {
        val strip = buildFilmstrip(
            frames = listOf(cell(1, 10L), cell(2, 20L)),
            currentPhotoId = 99L,
        )

        assertNull(strip)
    }

    @Test
    fun `只有一张有图的照片时返回 null`() {
        val strip = buildFilmstrip(
            frames = listOf(cell(1, 10L), cell(2, null), cell(3, null)),
            currentPhotoId = 10L,
        )

        assertNull(strip)
    }
}
