package com.example.jarvis.reminders

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.core.Exact
import com.example.jarvis.core.NextTime
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.data.ReminderEntity
import java.time.ZonedDateTime

object ReminderScheduler {
    const val ACTION_FIRE = "com.example.jarvis.reminder.FIRE"
    const val ACTION_SNOOZED_FIRE = "com.example.jarvis.reminder.SNOOZED_FIRE"
    const val ACTION_NAG = "com.example.jarvis.reminder.NAG"
    const val ACTION_DONE = "com.example.jarvis.reminder.DONE"
    const val ACTION_SNOOZE = "com.example.jarvis.reminder.SNOOZE"
    const val ACTION_FOCUS_START = "com.example.jarvis.reminder.FOCUS_START"
    const val ACTION_FOCUS_END = "com.example.jarvis.reminder.FOCUS_END"
    const val EXTRA_ID = "id"
    const val EXTRA_TITLE = "title"

    fun pi(context: Context, action: String, id: Long, title: String? = null): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("jarvis://reminder/$id"))
            .putExtra(EXTRA_ID, id)
        if (title != null) i.putExtra(EXTRA_TITLE, title)
        return PendingIntent.getBroadcast(
            context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun next(r: ReminderEntity, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        if (!r.enabled) return null
        val once = r.onceEpochDay
        if (once != null) {
            val t = ZonedDateTime.of(
                java.time.LocalDate.ofEpochDay(once),
                java.time.LocalTime.of(r.startMinutes / 60, r.startMinutes % 60),
                now.zone
            )
            return if (t.isAfter(now)) t else null
        }
        return NextTime.next(now, r.startMinutes, r.daysMask, r.intervalMinutes, r.endMinutes)
    }

    fun schedule(context: Context, r: ReminderEntity) {
        val fire = pi(context, ACTION_FIRE, r.id)
        Exact.cancel(context, fire)
        // Небольшой запас, чтобы только что сработавшее напоминание не запланировалось повторно
        val at = next(r, ZonedDateTime.now().plusSeconds(30)) ?: return
        Exact.set(context, at.toInstant().toEpochMilli(), fire)
    }

    fun cancel(context: Context, r: ReminderEntity) {
        listOf(ACTION_FIRE, ACTION_NAG, ACTION_SNOOZED_FIRE).forEach { Exact.cancel(context, pi(context, it, r.id)) }
        NagState(context).clear(r.id)
        Notifications.cancel(context, Notifications.reminderId(r.id))
    }

    /** Перепланировать всё: напоминания и будильники. Вызывается при запуске, после перезагрузки и после правок. */
    suspend fun rescheduleEverything(context: Context, fromBoot: Boolean = false) {
        val dao = JarvisDatabase.get(context).dao()
        dao.getReminders().forEach { schedule(context, it) }
        AlarmController.scheduleAll(context, dao.getAlarms())
        AlarmController.recoverSession(context, fromBoot)
    }
}

/** Помнит, какие напоминания ждут нажатия «Готово». */
class NagState(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("nag", Context.MODE_PRIVATE)
    fun start(id: Long) = p.edit().putBoolean("p$id", true).putInt("c$id", 0).apply()
    fun pending(id: Long) = p.getBoolean("p$id", false)
    fun inc(id: Long): Int = (p.getInt("c$id", 0) + 1).also { p.edit().putInt("c$id", it).apply() }
    fun clear(id: Long) = p.edit().remove("p$id").remove("c$id").apply()
}
