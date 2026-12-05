package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 连续挂帧的下一落点（D58）。
 *
 * 这组用例守的是**「别把照片挂到已有照片的帧上」**——`nextEmptyFrameAfter` 的返回值
 * 会直接成为下一次 `attachToFrame` 的帧号，选错一格就在事务里撞 `FrameOccupied`，
 * 用户看到一次莫名其妙的「这一帧已经有照片了」。
 */
class NextEmptyFrameTest {

    private fun cell(no: Int, filled: Boolean) = FrameCell(
        frameNo = no,
        photoId = if (filled) no.toLong() else null,
        thumbnailPath = if (filled) "/thumb/$no.jpg" else null,
    )

    @Test
    fun `返回当前帧之后最小的空帧号`() {
        val frames = listOf(cell(1, true), cell(2, false), cell(3, false), cell(4, true))
        assertEquals(2, nextEmptyFrameAfter(frames, afterFrameNo = 1))
    }

    @Test
    fun `跳过已占用的帧继续往后找`() {
        // 断点不能停：第 2 帧已被占，下一空帧是 3 而不是卡住
        val frames = listOf(cell(1, true), cell(2, true), cell(3, false), cell(4, false))
        assertEquals(3, nextEmptyFrameAfter(frames, afterFrameNo = 1))
    }

    @Test
    fun `不回头找前面的空帧`() {
        // 用户从第 5 帧开始挂，前面 1-4 空着也不回头——回到视线上方会以为点错了
        val frames = listOf(cell(1, false), cell(2, false), cell(5, false), cell(6, false))
        assertEquals(6, nextEmptyFrameAfter(frames, afterFrameNo = 5))
    }

    @Test
    fun `有照片但缩略图丢失的帧仍算已占用`() {
        // thumbnailPath 为 null 不代表空：文件被外部清理，photoId 仍在
        val broken = FrameCell(frameNo = 2, photoId = 99L, thumbnailPath = null)
        val frames = listOf(cell(1, true), broken, cell(3, false))
        assertEquals(3, nextEmptyFrameAfter(frames, afterFrameNo = 1))
    }

    @Test
    fun `卷尾没有空帧时返回null让调用方关面板`() {
        val frames = listOf(cell(1, true), cell(2, true), cell(3, true))
        assertNull(nextEmptyFrameAfter(frames, afterFrameNo = 2))
        assertNull(nextEmptyFrameAfter(frames, afterFrameNo = 3))
    }

    @Test
    fun `帧列表乱序也能取到最小的大于当前帧的空号`() {
        val frames = listOf(cell(4, false), cell(2, false), cell(3, false), cell(1, true))
        assertEquals(2, nextEmptyFrameAfter(frames, afterFrameNo = 1))
    }

    @Test
    fun `空帧列表返回null`() {
        assertNull(nextEmptyFrameAfter(emptyList(), afterFrameNo = 1))
    }
}
