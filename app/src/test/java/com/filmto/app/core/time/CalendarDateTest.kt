package com.filmto.app.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 日历日期时区换算的验证（D39）。
 *
 * 测的是四件一旦错了就会在真机上被用户看见的事：
 * 1. 存进库的值在本地时区是**当天 00:00**——详情页靠「时分都是 0」决定只显示日期，
 *    差一小时就会显示成 `08:00` 这种假时辰；
 * 2. 回填日历不错格——西半球时区差一格，用户会以为填的日期没保存上；
 * 3. 往返幂等——编辑页打开又原样保存，值不能漂移；
 * 4. 「今天」判定的上界是当天零点，不是此刻，否则选今天会被判成未来。
 *
 * 不测：`LocalDate.atStartOfDay` 在 DST 跳变时区的顺延行为。那是 Java 标准库的既定语义，
 * 自己再断言一遍等于把 JDK 的实现细节锁进测试里。
 */
class CalendarDateTest {

    private val shanghai = ZoneId.of("Asia/Shanghai") // UTC+8，无夏令时
    private val newYork = ZoneId.of("America/New_York") // UTC-4 / -5
    private val kiritimati = ZoneId.of("Pacific/Kiritimati") // UTC+14，极端正偏移

    /** 模拟 DatePicker 的返回值：UTC 当天的零点。 */
    private fun pickedUtc(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** 模拟本地时区某天零点的毫秒。 */
    private fun localMidnight(date: LocalDate, zone: ZoneId): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun `东八区 DatePicker 值转存库后是本地当天零点`() {
        val date = LocalDate.of(2025, 5, 20)

        val stored = CalendarDate.fromDatePickerMillis(pickedUtc(date), shanghai)
        val local = Instant.ofEpochMilli(stored).atZone(shanghai)

        // 这三条就是详情页「只显示日期」的判定条件
        assertEquals(2025, local.year)
        assertEquals(5, local.monthValue)
        assertEquals(20, local.dayOfMonth)
        assertEquals(0, local.hour)
        assertEquals(0, local.minute)
    }

    @Test
    fun `存库值回填 DatePicker 不错格`() {
        val date = LocalDate.of(1998, 12, 31)
        val stored = localMidnight(date, shanghai)

        val forPicker = CalendarDate.toDatePickerMillis(stored, shanghai)

        // 必须正好是 UTC 该日零点，多一分钟日历就会高亮成前一天/后一天
        assertEquals(pickedUtc(date), forPicker)
    }

    @Test
    fun `西半球时区回填不落到前一天`() {
        // UTC 05-20 00:00 在纽约仍是 05-19 20:00，直接取 UTC 日期会错一天
        val date = LocalDate.of(2025, 5, 20)

        val stored = CalendarDate.fromDatePickerMillis(pickedUtc(date), newYork)
        val local = Instant.ofEpochMilli(stored).atZone(newYork)

        assertEquals(20, local.dayOfMonth)
        assertEquals(0, local.hour)
    }

    @Test
    fun `极端正偏移时区回填不落到后一天`() {
        val date = LocalDate.of(2025, 5, 20)

        val stored = CalendarDate.fromDatePickerMillis(pickedUtc(date), kiritimati)
        val local = Instant.ofEpochMilli(stored).atZone(kiritimati)

        assertEquals(20, local.dayOfMonth)
        assertEquals(0, local.hour)
    }

    @Test
    fun `往返三个时区都幂等`() {
        val date = LocalDate.of(2024, 2, 29) // 闰日，用 29 号能顺带暴露越界

        for (zone in listOf(shanghai, newYork, kiritimati)) {
            val original = localMidnight(date, zone)
            val roundTrip = CalendarDate.fromDatePickerMillis(
                CalendarDate.toDatePickerMillis(original, zone),
                zone,
            )
            assertEquals("时区 $zone 往返发生了漂移", original, roundTrip)
        }
    }

    @Test
    fun `若干次往返不累积误差`() {
        val date = LocalDate.of(2025, 1, 1)
        var current = localMidnight(date, shanghai)

        repeat(20) {
            current = CalendarDate.fromDatePickerMillis(
                CalendarDate.toDatePickerMillis(current, shanghai),
                shanghai,
            )
        }

        assertEquals(localMidnight(date, shanghai), current)
    }

    @Test
    fun `今天零点是当天零点而不是此刻`() {
        // 东八区 2025-05-20 23:30
        val now = Instant.parse("2025-05-20T15:30:00Z").toEpochMilli()

        val today = CalendarDate.todayStart(shanghai, now)

        assertEquals(localMidnight(LocalDate.of(2025, 5, 20), shanghai), today)
        // 选「今天」不能被判成未来：这是校验写成 `> todayStart` 而不是 `> now` 的理由
        assertTrue(today < now)
    }

    @Test
    fun `跨日边界按各时区自己的今天算`() {
        // UTC 05-20 23:00：东八区已是 05-21 07:00，纽约还是 05-20 19:00
        val now = Instant.parse("2025-05-20T23:00:00Z").toEpochMilli()

        assertEquals(
            localMidnight(LocalDate.of(2025, 5, 21), shanghai),
            CalendarDate.todayStart(shanghai, now),
        )
        assertEquals(
            localMidnight(LocalDate.of(2025, 5, 20), newYork),
            CalendarDate.todayStart(newYork, now),
        )
    }
}
