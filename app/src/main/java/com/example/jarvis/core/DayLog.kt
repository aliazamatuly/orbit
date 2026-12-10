package com.example.jarvis.core

import android.content.Context
import com.example.jarvis.data.ReminderType
import java.time.LocalDate

/** Сколько раз за день отмечено «Готово» по каждому типу (вода, витамины...). Для колец прогресса. */
class DayLog(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("daylog", Context.MODE_PRIVATE)
    private fun key(type: ReminderType, day: Long) = "d${day}_${type.name}"

    fun count(type: ReminderType, day: Long = LocalDate.now().toEpochDay()): Int = p.getInt(key(type, day), 0)

    fun add(type: ReminderType, day: Long = LocalDate.now().toEpochDay()) {
        p.edit().putInt(key(type, day), count(type, day) + 1).apply()
    }

    fun undo(type: ReminderType, day: Long = LocalDate.now().toEpochDay()) {
        p.edit().putInt(key(type, day), (count(type, day) - 1).coerceAtLeast(0)).apply()
    }
}
