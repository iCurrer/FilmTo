package com.filmto.app.domain.model

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 状态机的「下一步」与日期规则（D47）。
 *
 * ## 为什么先测这个纯函数
 *
 * `DATA_MODEL §5` 定了三条：单向、禁止跳级、`RETURNED` 不可回退，外加两条日期联动。
 * 这些规则一旦写错，坏的是**已经写进库的历史**——一条被跳过的状态没有留下痕迹，
 * 事后无法判断某卷到底送没送洗。所以判定必须是一个不碰 IO、不带时钟的纯函数，
 * 每条规则都能用固定日期钉死。
 *
 * 用例分三组：
 * 1. 五态的下一步（含终态返回 null）；
 * 2. 日期校验（必填 / 未来 / 早于装卷 / 早于送洗 / 边界"今天"）；
 * 3. 写入计划里到底动哪几列（多写一列就是改掉别人的数据）。
 */
class RollTransitionTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    /** 固定「今天」为 2026-12-05，避免用例随真实日期漂移。 */
    private val today = date(2026, 12, 5)
    private val yesterday = date(2026, 12, 4)
    private val tomorrow = date(2026, 12, 6)
    private val lastMonth = date(2026, 11, 5)

    private fun date(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun plan(
        status: RollStatus,
        loadedAt: Long? = null,
        sentAt: Long? = null,
        developedAt: Long? = null,
        requestedDate: Long? = null,
    ) = planRollAdvance(
        status = status,
        loadedAt = loadedAt,
        sentAt = sentAt,
        developedAt = developedAt,
        requestedDate = requestedDate,
        todayStart = today,
    )

    // ---- 1. 下一步 ----

    @Test
    fun `五态的下一步逐级递进`() {
        assertEquals(RollTransition.START_SHOOTING, RollStatus.NOT_STARTED.nextTransition())
        assertEquals(RollTransition.FINISH_SHOOTING, RollStatus.SHOOTING.nextTransition())
        assertEquals(RollTransition.SEND_TO_LAB, RollStatus.SHOT.nextTransition())
        assertEquals(RollTransition.MARK_RETURNED, RollStatus.DEVELOPING.nextTransition())
    }

    @Test
    fun `已归档是终态`() {
        assertNull(RollStatus.RETURNED.nextTransition())
        assertEquals(
            RollAdvancePlan.Reject(RollAdvanceRejection.ALREADY_RETURNED),
            plan(RollStatus.RETURNED, requestedDate = today),
        )
    }

    @Test
    fun `从初始态连走四步刚好到终态`() {
        // 这条是「不跳级」的反向证明：四步之外没有第五步，少走一步也到不了 RETURNED
        var status = RollStatus.NOT_STARTED
        repeat(4) {
            status = status.nextTransition()!!.to
        }
        assertEquals(RollStatus.RETURNED, status)
        assertNull(status.nextTransition())
    }

    @Test
    fun `只有后两步需要日期`() {
        assertTrue(
            RollTransition.entries.filter { it.needsDate } ==
                listOf(RollTransition.SEND_TO_LAB, RollTransition.MARK_RETURNED),
        )
    }

    // ---- 2. 日期校验 ----

    @Test
    fun `送洗没有日期被拒`() {
        assertEquals(
            RollAdvancePlan.Reject(RollAdvanceRejection.DATE_REQUIRED),
            plan(RollStatus.SHOT),
        )
    }

    @Test
    fun `送洗日期不能是未来`() {
        assertEquals(
            RollAdvancePlan.Reject(RollAdvanceRejection.DATE_IN_FUTURE),
            plan(RollStatus.SHOT, requestedDate = tomorrow),
        )
    }

    @Test
    fun `送洗日期可以是今天`() {
        // 上界必须是「今天零点」而不是此刻：用此刻比较会把今天判成未来，
        // 用户今天送洗的卷会被无理由拦下
        val result = plan(RollStatus.SHOT, requestedDate = today)
        assertTrue(result is RollAdvancePlan.Advance)
    }

    @Test
    fun `送洗日期不能早于装卷`() {
        assertEquals(
            RollAdvancePlan.Reject(RollAdvanceRejection.DATE_BEFORE_LOADED),
            plan(RollStatus.SHOT, loadedAt = today, requestedDate = yesterday),
        )
    }

    @Test
    fun `没记装卷日期时不拦送洗`() {
        // 只记得送洗日、不记得装卷日的情况很常见，缺一个就无从比较
        val result = plan(RollStatus.SHOT, loadedAt = null, requestedDate = lastMonth)
        assertTrue(result is RollAdvancePlan.Advance)
    }

    @Test
    fun `取回日期不能早于送洗`() {
        assertEquals(
            RollAdvancePlan.Reject(RollAdvanceRejection.DATE_BEFORE_SENT),
            plan(RollStatus.DEVELOPING, sentAt = today, requestedDate = yesterday),
        )
    }

    @Test
    fun `没记送洗日期时不拦取回`() {
        val result = plan(RollStatus.DEVELOPING, sentAt = null, requestedDate = today)
        assertTrue(result is RollAdvancePlan.Advance)
    }

    // ---- 3. 写入计划 ----

    @Test
    fun `开始拍摄不写任何日期`() {
        // 用户可能半个月前就装卷了，拿今天当装卷日期是编一条没发生过的记录
        assertEquals(
            RollAdvancePlan.Advance(RollTransition.START_SHOOTING),
            plan(RollStatus.NOT_STARTED, requestedDate = today),
        )
    }

    @Test
    fun `送入日期被忽略的步骤不落库`() {
        // 不需要日期的两步即使调用方传了日期，也不能写进任何一个日期列
        val result = plan(RollStatus.SHOOTING, requestedDate = today)
        assertEquals(RollAdvancePlan.Advance(RollTransition.FINISH_SHOOTING), result)
    }

    @Test
    fun `送洗只写 sentAt`() {
        assertEquals(
            RollAdvancePlan.Advance(RollTransition.SEND_TO_LAB, sentAt = today),
            plan(RollStatus.SHOT, requestedDate = today),
        )
    }

    @Test
    fun `取回时库里没有冲洗日期就补上`() {
        // DATA_MODEL §5：进入 RETURNED 要求 returnedAt 与 completedAt 非空；
        // developedAt 在这一步补上"冲洗完成 = 取回日"
        assertEquals(
            RollAdvancePlan.Advance(
                transition = RollTransition.MARK_RETURNED,
                developedAt = today,
                returnedAt = today,
                completedAt = today,
            ),
            plan(RollStatus.DEVELOPING, sentAt = lastMonth, requestedDate = today),
        )
    }

    @Test
    fun `取回不覆盖已有的冲洗日期`() {
        // 建卷时补录过冲洗日期的卷（D42），那一栏早就有值。
        // 计划里必须给 null（= 这一列不动），否则用户记的日期会被取回日覆盖；
        // 靠 SQL 的 COALESCE 是挡不住的：参数有值它就写
        assertEquals(
            RollAdvancePlan.Advance(
                transition = RollTransition.MARK_RETURNED,
                developedAt = null,
                returnedAt = today,
                completedAt = today,
            ),
            plan(
                RollStatus.DEVELOPING,
                sentAt = lastMonth,
                developedAt = lastMonth,
                requestedDate = today,
            ),
        )
    }
}
