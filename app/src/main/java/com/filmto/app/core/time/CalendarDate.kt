package com.filmto.app.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * 日历日期的时区换算（D39）。
 *
 * ## 为什么需要这个文件
 *
 * 两套「当天 00:00」的含义不一样，混用会显示成「早上 8 点拍的」：
 *
 * - `DatePickerState.selectedDateMillis` 返回的是 **UTC 当天 00:00**；
 * - 本项目存库的约定是 **本地时区当天 00:00**。
 *
 * 直接存 DatePicker 的值，在东八区读回来就是当天 `08:00`。而详情页
 * [com.filmto.app.feature.detail.PhotoDetailScreen] 的日期格式化有一条规则：
 * **时分都为 0 时只显示日期，否则带时辰**。于是 08:00 会走进「带时辰」分支，
 * 每张手动填过日期的照片都显示 `2025.05.20 08:00`，看起来像精确到分钟的记录——是假信息。
 *
 * 反过来存储值直接喂给 DatePicker，在西半球时区会算成前一天，日历上高亮错格。
 *
 * ## 约定
 *
 * 所有函数都显式接收 [ZoneId]，不在这里读 `ZoneId.systemDefault()`：
 * 默认值由调用方传，单测才能注入固定时区验证边界。中国无夏令时，
 * 但 [LocalDate.atStartOfDay] 对 DST 跳变时区（如巴西、智利）会顺延一小时，
 * 这是 Java 标准库的正确行为，不要自己减一小时去"修正"。
 */
object CalendarDate {

    /**
     * 本地时区的某个时刻 → DatePicker 需要的 UTC 当天 `00:00`。
     *
     * 用于把数据库里的值回填进日历：先取它在**本地**的日期，再把这个日期摆到 UTC 零点，
     * DatePicker 在什么时区读都是同一格。
     */
    fun toDatePickerMillis(localMillis: Long, zone: ZoneId): Long {
        val date = localDateOf(localMillis, zone)
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    /**
     * DatePicker 返回的 UTC 当天 `00:00` → 本地时区当天 `00:00`。
     *
     * 存库前必须过这一道，否则详情页会显示成「零点后若干小时」的假时辰。
     */
    fun fromDatePickerMillis(utcMillis: Long, zone: ZoneId): Long {
        val date = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
        return date.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** 取某个时刻在指定时区下的日历日期。 */
    fun localDateOf(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /**
     * 今天（指定时区）的零点。
     *
     * 校验「拍摄日期不能晚于今天」时用它做上界，而不是用 `System.currentTimeMillis()`：
     * 拿当前时刻比较会把「今天」判成未来，用户选今天拍照会被拦下来。
     */
    fun todayStart(zone: ZoneId, nowMillis: Long): Long =
        Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()
}
