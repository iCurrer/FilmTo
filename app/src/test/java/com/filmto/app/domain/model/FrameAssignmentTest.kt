package com.filmto.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 批量归卷的落点规划（D56）。
 *
 * 这条规则是批量归卷唯一会出错的地方：错了不会报异常、不会崩，
 * 表现只是「照片挂到了错误的帧」——用户对着负片比第 3 帧，看到的却是第 7 帧。
 * 所以规则本身必须是纯函数，必须有测试。
 */
class FrameAssignmentTest {

    @Test
    fun `空位足够时第 i 张落到第 i 个空位`() {
        assertEquals(listOf(1, 2, 3), planFrameAssignment(listOf(1, 2, 3, 4, 5), count = 3))
    }

    @Test
    fun `空位乱序传入也按升序填`() {
        // 查询已 ORDER BY，但纯函数不该依赖调用方听话
        assertEquals(listOf(2, 5, 9), planFrameAssignment(listOf(9, 2, 5), count = 3))
    }

    @Test
    fun `中间有空档时跨过去继续填`() {
        // 典型场景：第 5 帧已被手动挂过，剩下 35 张扫描图来批量归卷。
        // 第 6 张扫描图必须落到第 6 帧——停在断点会让 31 张留给用户逐帧手点。
        assertEquals(
            listOf(1, 2, 3, 4, 6, 7),
            planFrameAssignment(listOf(1, 2, 3, 4, 6, 7, 8), count = 6),
        )
    }

    @Test
    fun `空位不够时只落得进装得下的`() {
        assertEquals(listOf(11, 12), planFrameAssignment(listOf(11, 12), count = 5))
    }

    @Test
    fun `零张或没有空位都返回空表`() {
        assertTrue(planFrameAssignment(listOf(1, 2), count = 0).isEmpty())
        assertTrue(planFrameAssignment(emptyList(), count = 3).isEmpty())
        assertTrue(planFrameAssignment(emptyList(), count = 0).isEmpty())
    }

    @Test
    fun `负数张数不炸也不给结果`() {
        assertTrue(planFrameAssignment(listOf(1, 2), count = -1).isEmpty())
    }
}
