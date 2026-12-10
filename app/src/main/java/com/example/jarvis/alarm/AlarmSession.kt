package com.example.jarvis.alarm

import android.content.Context

/** Состояние текущего утреннего «сеанса» будильника. Хранится на диске, чтобы пережить перезапуск. */
class AlarmSession(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("alarm_session", Context.MODE_PRIVATE)

    var phase: String
        get() = p.getString("phase", IDLE) ?: IDLE
        set(v) = p.edit().putString("phase", v).apply()

    var missedRounds: Int
        get() = p.getInt("missed", 0)
        set(v) = p.edit().putInt("missed", v).apply()

    var checksPassed: Int
        get() = p.getInt("checks", 0)
        set(v) = p.edit().putInt("checks", v).apply()

    /** Все пропуски за утро (в отличие от missedRounds не обнуляется после примеров). */
    var totalMissed: Int
        get() = p.getInt("totalMissed", 0)
        set(v) = p.edit().putInt("totalMissed", v).apply()

    /** Тестовый звонок из настроек: не влияет на серию. */
    var isTest: Boolean
        get() = p.getBoolean("isTest", false)
        set(v) = p.edit().putBoolean("isTest", v).apply()

    var smsSent: Boolean
        get() = p.getBoolean("smsSent", false)
        set(v) = p.edit().putBoolean("smsSent", v).apply()

    var startedAt: Long
        get() = p.getLong("startedAt", 0L)
        set(v) = p.edit().putLong("startedAt", v).apply()

    /** Громкость будильника до того, как Jarvis выкрутил её на максимум. -1 = не сохранена. */
    var savedVolume: Int
        get() = p.getInt("savedVolume", -1)
        set(v) = p.edit().putInt("savedVolume", v).apply()

    val active: Boolean get() = phase in ACTIVE

    /** Начать новый сеанс, если сейчас нет активного. */
    fun beginIfIdle() {
        if (active && System.currentTimeMillis() - startedAt < MAX_SESSION_MS) return
        p.edit()
            .putString("phase", WAIT_RETRY)
            .putInt("missed", 0)
            .putInt("totalMissed", 0)
            .putBoolean("isTest", false)
            .putInt("checks", 0)
            .putBoolean("smsSent", false)
            .putLong("startedAt", System.currentTimeMillis())
            .apply()
    }

    fun finish() {
        p.edit().putString("phase", DONE).putInt("missed", 0).apply()
    }

    companion object {
        const val IDLE = "IDLE"
        const val RINGING = "RINGING"
        const val WAIT_RETRY = "WAIT_RETRY"
        const val WAIT_CHECK = "WAIT_CHECK"
        const val CHECKING = "CHECKING"
        const val DONE = "DONE"
        val ACTIVE = setOf(RINGING, WAIT_RETRY, WAIT_CHECK, CHECKING)
        /** Сеанс старше 5 часов считается брошенным. */
        const val MAX_SESSION_MS = 5 * 60 * 60 * 1000L
    }
}
