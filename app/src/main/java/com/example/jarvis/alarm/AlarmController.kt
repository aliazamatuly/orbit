package com.example.jarvis.alarm

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.jarvis.core.Exact
import com.example.jarvis.core.NextTime
import com.example.jarvis.core.TimeText
import com.example.jarvis.data.AlarmEntity
import com.example.jarvis.data.JarvisDatabase
import java.time.LocalDate
import java.time.ZonedDateTime

object AlarmController {
    const val ACTION_RING = "com.example.jarvis.alarm.RING"
    const val ACTION_SESSION_RING = "com.example.jarvis.alarm.SESSION_RING"
    const val ACTION_SESSION_CHECK = "com.example.jarvis.alarm.SESSION_CHECK"
    const val EXTRA_ALARM_ID = "alarmId"

    private fun broadcast(context: Context, action: String, data: String, alarmId: Long = -1): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, AlarmReceiver::class.java)
                .setAction(action)
                .setData(Uri.parse(data))
                .putExtra(EXTRA_ALARM_ID, alarmId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun alarmPi(context: Context, id: Long) = broadcast(context, ACTION_RING, "jarvis://alarm/$id", id)
    private fun sessionPi(context: Context, action: String) = broadcast(context, action, "jarvis://alarm/session")

    fun nextFor(a: AlarmEntity, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? =
        if (!a.enabled) null else NextTime.next(now, a.timeMinutes, a.daysMask)

    fun schedule(context: Context, a: AlarmEntity) {
        val pi = alarmPi(context, a.id)
        Exact.cancel(context, pi)
        val at = nextFor(a, ZonedDateTime.now().plusSeconds(30)) ?: return
        Exact.alarmClock(context, at.toInstant().toEpochMilli(), pi)
    }

    fun cancel(context: Context, a: AlarmEntity) = Exact.cancel(context, alarmPi(context, a.id))

    fun scheduleAll(context: Context, alarms: List<AlarmEntity>) = alarms.forEach { schedule(context, it) }

    suspend fun nextAlarm(context: Context): Pair<AlarmEntity, ZonedDateTime>? =
        JarvisDatabase.get(context).dao().getAlarms()
            .mapNotNull { a -> nextFor(a)?.let { a to it } }
            .minByOrNull { it.second }

    fun describe(at: ZonedDateTime): String {
        val today = LocalDate.now(at.zone)
        val day = when (at.toLocalDate()) {
            today -> "сегодня"
            today.plusDays(1) -> "завтра"
            // Дальше завтра: день недели и дата, чтобы «пт» не путался с прошедшей пятницей
            else -> com.example.jarvis.core.Days.SHORT[at.dayOfWeek.value - 1].lowercase() + ", " +
                at.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag("ru-RU")))
        }
        return "$day в ${TimeText.hm(at.hour * 60 + at.minute)}"
    }

    suspend fun nextAlarmText(context: Context): String? =
        nextAlarm(context)?.let { "Будильник: ${describe(it.second)}" }

    fun scheduleSessionRing(context: Context, delayMs: Long) {
        Exact.alarmClock(context, System.currentTimeMillis() + delayMs, sessionPi(context, ACTION_SESSION_RING))
    }

    fun scheduleSessionCheck(context: Context, delayMs: Long) {
        Exact.alarmClock(context, System.currentTimeMillis() + delayMs, sessionPi(context, ACTION_SESSION_CHECK))
    }

    fun cancelSession(context: Context) {
        Exact.cancel(context, sessionPi(context, ACTION_SESSION_RING))
        Exact.cancel(context, sessionPi(context, ACTION_SESSION_CHECK))
    }

    /** Тестовый звонок: полный сценарий будильника через [delayMs]. */
    fun test(context: Context, delayMs: Long = 10_000L) {
        val s = AlarmSession(context)
        s.finish()
        s.beginIfIdle()
        s.isTest = true
        scheduleSessionRing(context, delayMs)
    }

    /**
     * Если процесс был убит или телефон перезагружен посреди будильника, продолжаем сеанс.
     * [fromBoot]: после перезагрузки все запланированные срабатывания пропадают, ставим их заново.
     */
    fun recoverSession(context: Context, fromBoot: Boolean = false) {
        val s = AlarmSession(context)
        if (!s.active) return
        if (System.currentTimeMillis() - s.startedAt > AlarmSession.MAX_SESSION_MS) {
            s.finish()
            return
        }
        when (s.phase) {
            AlarmSession.RINGING, AlarmSession.CHECKING -> {
                // Звук играл, когда процесс умер: звоним снова через минуту
                s.phase = AlarmSession.WAIT_RETRY
                scheduleSessionRing(context, 60_000L)
            }
            AlarmSession.WAIT_RETRY -> if (fromBoot) scheduleSessionRing(context, 60_000L)
            AlarmSession.WAIT_CHECK -> if (fromBoot) scheduleSessionCheck(context, 60_000L)
        }
    }
}
