package com.example.study.util

import com.example.study.data.local.WeekParity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

object DateTimeFormatters {
    private val zoneId: ZoneId = ZoneId.systemDefault()
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.getDefault())
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.getDefault())

    fun formatDateTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(dateTimeFormatter)

    fun formatDate(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(dateFormatter)

    fun formatMinutes(minutesFromMidnight: Int): String {
        val m = minutesFromMidnight.coerceIn(0, 23 * 60 + 59)
        val hh = m / 60
        val mm = m % 60
        return String.format(Locale.getDefault(), "%02d:%02d", hh, mm)
    }

    fun currentIsoDayOfWeek(nowEpochMs: Long = System.currentTimeMillis()): Int =
        Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).dayOfWeek.value

    fun mondayOfWeek(date: LocalDate = LocalDate.now(zoneId)): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun mondayEpochMs(date: LocalDate = LocalDate.now(zoneId)): Long =
        mondayOfWeek(date).atStartOfDay(zoneId).toInstant().toEpochMilli()

    fun weekParityForDate(
        targetDate: LocalDate,
        configuredCurrentWeekParity: WeekParity,
        referenceMondayEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): WeekParity {
        val currentMonday = mondayOfWeek(Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate())
        val baseMonday = if (referenceMondayEpochMs > 0L) {
            Instant.ofEpochMilli(referenceMondayEpochMs).atZone(zoneId).toLocalDate()
        } else {
            currentMonday
        }
        val targetMonday = mondayOfWeek(targetDate)
        val weekDiff = ChronoUnit.WEEKS.between(baseMonday, targetMonday)
        return if (Math.abs(weekDiff) % 2L == 0L) {
            configuredCurrentWeekParity
        } else {
            configuredCurrentWeekParity.toggled()
        }
    }

    fun isSameDay(epochMs: Long?, day: LocalDate = LocalDate.now(zoneId)): Boolean {
        if (epochMs == null) return false
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate() == day
    }

    fun toEpochMs(date: LocalDate, hour: Int, minute: Int): Long =
        LocalDateTime.of(date.year, date.month, date.dayOfMonth, hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()

    fun localDateFromEpochMs(epochMs: Long): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()

    fun hourFromEpochMs(epochMs: Long): Int =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).hour

    fun minuteFromEpochMs(epochMs: Long): Int =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).minute

    fun dayNameRu(isoDay: Int): String = when (isoDay) {
        1 -> "Понедельник"
        2 -> "Вторник"
        3 -> "Среда"
        4 -> "Четверг"
        5 -> "Пятница"
        6 -> "Суббота"
        7 -> "Воскресенье"
        else -> "День $isoDay"
    }
}
