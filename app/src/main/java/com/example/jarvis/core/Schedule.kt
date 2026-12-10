package com.example.jarvis.core

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

/** Дни недели как битовая маска: бит 0 = понедельник ... бит 6 = воскресенье. */
object Days {
    const val ALL = 0b1111111
    const val WEEKDAYS = 0b0011111
    const val WEEKEND = 0b1100000
    val SHORT = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    fun bit(day: DayOfWeek): Int = 1 shl (day.value - 1)
    fun contains(mask: Int, day: DayOfWeek): Boolean = mask and bit(day) != 0
    fun toggle(mask: Int, index: Int): Int = mask xor (1 shl index)

    fun describe(mask: Int): String = when (mask and ALL) {
        ALL -> "каждый день"
        WEEKDAYS -> "по будням"
        WEEKEND -> "по выходным"
        0 -> "дни не выбраны"
        else -> SHORT.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(", ")
    }
}

object TimeText {
    fun hm(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
}

/** Расчёт следующего срабатывания. Чистая логика без Android, проверяется тестами. */
object NextTime {

    /** Все минуты дня, в которые срабатывает напоминание. */
    fun occurrencesOfDay(startMinutes: Int, intervalMinutes: Int, endMinutes: Int?): List<Int> =
        if (intervalMinutes > 0 && endMinutes != null && endMinutes > startMinutes) {
            (startMinutes..endMinutes step intervalMinutes).toList()
        } else {
            listOf(startMinutes)
        }

    /** Ближайший момент строго позже [now] или null, если дни не выбраны. */
    fun next(
        now: ZonedDateTime,
        startMinutes: Int,
        daysMask: Int,
        intervalMinutes: Int = 0,
        endMinutes: Int? = null
    ): ZonedDateTime? {
        if (daysMask and Days.ALL == 0) return null
        val times = occurrencesOfDay(startMinutes, intervalMinutes, endMinutes)
        for (d in 0L..7L) {
            val date = now.toLocalDate().plusDays(d)
            if (!Days.contains(daysMask, date.dayOfWeek)) continue
            for (m in times) {
                val t = ZonedDateTime.of(date, LocalTime.of(m / 60, m % 60), now.zone)
                if (t.isAfter(now)) return t
            }
        }
        return null
    }
}

/** Человеческие подписи для сроков. */
object DueText {
    fun relative(dueAtMs: Long, nowMs: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val due = java.time.Instant.ofEpochMilli(dueAtMs).atZone(zone)
        val now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone)
        val days = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), due.toLocalDate())
        val time = TimeText.hm(due.hour * 60 + due.minute)
        return when {
            dueAtMs < nowMs -> "просрочено"
            days == 0L -> "сегодня до $time"
            days == 1L -> "завтра до $time"
            days < 7L -> "через $days дн. (${Days.SHORT[due.dayOfWeek.value - 1]} $time)"
            else -> "через $days дн."
        }
    }
}
