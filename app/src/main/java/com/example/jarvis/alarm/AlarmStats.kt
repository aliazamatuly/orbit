package com.example.jarvis.alarm

import android.content.Context
import java.time.LocalDate

/** Серия утр подряд, когда ты встал с первого звонка. */
class AlarmStats(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("alarm_stats", Context.MODE_PRIVATE)

    val streak: Int get() = p.getInt("streak", 0)
    val best: Int get() = p.getInt("best", 0)

    /** Вызывается, когда утренний сеанс будильника завершён. */
    fun record(cleanWake: Boolean) {
        val today = LocalDate.now().toEpochDay()
        if (p.getLong("lastDay", -1L) == today) return
        val newStreak = if (cleanWake) streak + 1 else 0
        p.edit()
            .putLong("lastDay", today)
            .putInt("streak", newStreak)
            .putInt("best", maxOf(best, newStreak))
            .apply()
    }
}
