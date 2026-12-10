package com.example.jarvis.core

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import java.time.LocalTime

/**
 * «Не говорить вслух»: Jarvis отвечает только текстом. Включается вручную, на парах
 * (по расписанию из «Учёбы», ±5 минут) и когда телефон на беззвучном или в «Не беспокоить».
 */
object QuietMode {
    /** Пары сегодня в минутах от полуночи; обновляется при открытии Jarvis. */
    @Volatile var classWindows: List<IntRange> = emptyList()

    fun updateClasses(context: Context) {
        classWindows = runCatching {
            com.example.jarvis.study.StudyBridge.todayClasses(context).map { (it.startMinutes - 5)..(it.endMinutes + 5) }
        }.getOrDefault(emptyList())
    }

    /** Почему сейчас тихо, или null, если можно говорить. */
    fun reason(context: Context): String? {
        val s = AppSettings(context)
        val until = s.quietUntil
        val now = System.currentTimeMillis()
        if (until == -1L) return "включён вручную"
        if (until > now) return "до " + TimeText.hm(java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute })
        if (until in 1 until now) s.quietUntil = 0L
        if (s.quietInClass) {
            val t = LocalTime.now().let { it.hour * 60 + it.minute }
            if (classWindows.any { t in it }) return "идёт пара"
        }
        if (s.quietWhenSilent) {
            val am = context.getSystemService(AudioManager::class.java)
            if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return "телефон на беззвучном"
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm != null && nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return "режим «Не беспокоить»"
        }
        return null
    }

    fun isQuiet(context: Context) = reason(context) != null

    /** minutes = 0 выключить, -1 пока не выключу. */
    fun set(context: Context, minutes: Int) {
        AppSettings(context).quietUntil = when {
            minutes == 0 -> 0L
            minutes < 0 -> -1L
            else -> System.currentTimeMillis() + minutes * 60_000L
        }
    }
}
