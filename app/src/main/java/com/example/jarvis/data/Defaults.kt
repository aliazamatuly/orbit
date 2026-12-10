package com.example.jarvis.data

import com.example.jarvis.core.Days

/** Стартовый набор напоминаний. Всё можно поменять или выключить на вкладке «Режим». */
object Defaults {
    private fun t(h: Int, m: Int = 0) = h * 60 + m

    val reminders = listOf(
        ReminderEntity(
            type = ReminderType.BEDTIME.name,
            title = "Пора спать",
            message = "Уже поздно, ложись. Завтра будет легче.",
            startMinutes = t(1, 30),
            nagMinutes = 15, nagMax = 8
        ),
        ReminderEntity(
            type = ReminderType.VITAMINS.name,
            title = "Витамины",
            message = "Выпей витамины, это 10 секунд.",
            startMinutes = t(13),
            nagMinutes = 30, nagMax = 3
        ),
        ReminderEntity(
            type = ReminderType.WATER.name,
            title = "Вода",
            message = "Стакан воды.",
            startMinutes = t(12), intervalMinutes = 120, endMinutes = t(22)
        ),
        ReminderEntity(
            type = ReminderType.CHORE.name,
            title = "Вынести мусор",
            message = "Один пакет, две минуты.",
            startMinutes = t(20), daysMask = 0b1000100, // среда и воскресенье
            nagMinutes = 30, nagMax = 2
        ),
        ReminderEntity(
            type = ReminderType.CHORE.name,
            title = "Убраться 15 минут",
            message = "Только 15 минут, потом можно остановиться.",
            startMinutes = t(15), daysMask = 0b0100000 // суббота
        ),
        ReminderEntity(
            type = ReminderType.STUDY.name,
            title = "Учебный блок",
            message = "25 минут учёбы, потом перерыв.",
            startMinutes = t(16), daysMask = Days.WEEKDAYS,
            nagMinutes = 20, nagMax = 2
        ),
        ReminderEntity(
            type = ReminderType.GYM.name,
            title = "Зал",
            message = "Сегодня тренировка. Собери сумку.",
            startMinutes = t(18), daysMask = 0b0010101 // пн, ср, пт
        )
    )

    val alarm = AlarmEntity(timeMinutes = t(10), daysMask = Days.ALL, enabled = false)
}
