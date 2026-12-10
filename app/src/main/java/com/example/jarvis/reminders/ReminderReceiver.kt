package com.example.jarvis.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.ali.R
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.DayLog
import com.example.jarvis.core.DueText
import com.example.jarvis.core.Exact
import com.example.jarvis.core.TimeText
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.data.ReminderEntity
import com.example.jarvis.data.ReminderType
import com.example.jarvis.data.kind
import com.example.jarvis.study.StudyBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val ctx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handle(ctx, intent)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, -1L)
        val dao = JarvisDatabase.get(ctx).dao()
        val nag = NagState(ctx)
        val now = System.currentTimeMillis()

        when (intent.action) {
            ReminderScheduler.ACTION_FIRE, ReminderScheduler.ACTION_SNOOZED_FIRE -> {
                val r = dao.getReminder(id) ?: return
                if (intent.action == ReminderScheduler.ACTION_FIRE) {
                    if (!r.enabled) return
                    if (r.onceEpochDay != null) {
                        dao.upsertReminder(r.copy(enabled = false)) // разовое: больше не повторять
                    } else {
                        ReminderScheduler.schedule(ctx, r) // следующее срабатывание
                    }
                }
                show(ctx, r, round = 0)
                if (r.nagMinutes > 0 && r.nagMax > 0) {
                    nag.start(r.id)
                    Exact.set(ctx, now + r.nagMinutes * 60_000L, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_NAG, r.id))
                }
            }

            ReminderScheduler.ACTION_NAG -> {
                if (!nag.pending(id)) return
                val r = dao.getReminder(id) ?: return
                val round = nag.inc(id)
                show(ctx, r, round)
                if (round < r.nagMax) {
                    Exact.set(ctx, now + r.nagMinutes * 60_000L, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_NAG, r.id))
                } else {
                    nag.clear(id)
                }
            }

            ReminderScheduler.ACTION_DONE -> {
                nag.clear(id)
                Exact.cancel(ctx, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_NAG, id))
                Notifications.cancel(ctx, Notifications.reminderId(id))
                val r = dao.getReminder(id)
                if (r != null) DayLog(ctx).add(r.kind)
                if (r?.kind == ReminderType.BEDTIME) goodNight(ctx)
            }

            ReminderScheduler.ACTION_SNOOZE -> {
                nag.clear(id)
                Exact.cancel(ctx, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_NAG, id))
                Notifications.cancel(ctx, Notifications.reminderId(id))
                Exact.set(ctx, now + 10 * 60_000L, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_SNOOZED_FIRE, id))
            }

            ReminderScheduler.ACTION_FOCUS_START -> {
                nag.clear(id)
                Exact.cancel(ctx, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_NAG, id))
                Notifications.cancel(ctx, Notifications.reminderId(id))
                startFocus(ctx, id, intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "Учебный блок")
            }

            ReminderScheduler.ACTION_FOCUS_END -> {
                Notifications.cancel(ctx, Notifications.ID_FOCUS)
                val n = NotificationCompat.Builder(ctx, Notifications.CH_REMINDER)
                    .setSmallIcon(R.drawable.ic_stat_jarvis)
                    .setContentTitle("Блок закончен")
                    .setContentText("Перерыв 5 минут: встань, попей воды. Ты молодец.")
                    .setAutoCancel(true)
                    .setContentIntent(Notifications.openAppIntent(ctx))
                    .build()
                Notifications.notify(ctx, Notifications.ID_FOCUS, n)
            }
        }
    }

    /** Запускает учебный блок с обратным отсчётом в шторке. Можно вызывать и из приложения. */
    companion object {
        fun startFocus(ctx: Context, id: Long, title: String, customMinutes: Int? = null) {
            val minutes = customMinutes?.coerceIn(5, 120) ?: AppSettings(ctx).focusMinutes
            val end = System.currentTimeMillis() + minutes * 60_000L
            val n = NotificationCompat.Builder(ctx, Notifications.CH_FOCUS)
                .setSmallIcon(R.drawable.ic_stat_jarvis)
                .setContentTitle("$title: $minutes минут")
                .setContentText("Только это дело. Телефон отложи.")
                .setOngoing(true)
                .setWhen(end)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setShowWhen(true)
                .setContentIntent(Notifications.openAppIntent(ctx))
                .build()
            Notifications.notify(ctx, Notifications.ID_FOCUS, n)
            Exact.set(ctx, end, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_FOCUS_END, id))
        }
    }

    private fun show(ctx: Context, r: ReminderEntity, round: Int) {
        val settings = AppSettings(ctx)
        var text = when {
            r.kind == ReminderType.BEDTIME -> bedtimeText(r, round)
            round > 0 -> "${r.message.ifBlank { r.title }} (напоминаю ещё раз)"
            else -> r.message.ifBlank { r.title }
        }
        if (r.kind == ReminderType.STUDY) {
            val d = StudyBridge.upcomingDeadlines(ctx).firstOrNull { it.dueAtMs >= System.currentTimeMillis() }
            if (d != null) text += "\nПредлагаю: ${d.courseName} · ${d.title} (${DueText.relative(d.dueAtMs)})"
        }

        val b = NotificationCompat.Builder(ctx, Notifications.CH_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(r.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(Notifications.openAppIntent(ctx))
            .addAction(0, if (r.kind == ReminderType.BEDTIME) "Ложусь" else "Готово",
                ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_DONE, r.id))

        if (r.kind == ReminderType.STUDY) {
            b.addAction(0, "Начать ${settings.focusMinutes} мин",
                ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_FOCUS_START, r.id, r.title))
        }
        if (r.kind != ReminderType.BEDTIME) {
            b.addAction(0, "Через 10 мин", ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_SNOOZE, r.id))
        }
        Notifications.notify(ctx, Notifications.reminderId(r.id), b.build())
    }

    private fun bedtimeText(r: ReminderEntity, round: Int): String {
        val now = LocalTime.now()
        val time = TimeText.hm(now.hour * 60 + now.minute)
        return when (round) {
            0 -> r.message.ifBlank { "Уже поздно, ложись." }
            1 -> "Уже $time. Телефон в сторону, ложись."
            2 -> "Серьёзно, пора спать. Каждые 15 минут сна сейчас = бодрость утром."
            3 -> "Я не отстану. Нажми «Ложусь» и выключи экран."
            else -> "Уже $time. Завтрашний ты скажет спасибо. Ложись."
        }
    }

    private suspend fun goodNight(ctx: Context) {
        val next = AlarmController.nextAlarmText(ctx)
        val n = NotificationCompat.Builder(ctx, Notifications.CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Спокойной ночи")
            .setContentText(next ?: "Будильник не включён. Если нужен, включи его в Jarvis.")
            .setAutoCancel(true)
            .setTimeoutAfter(20_000)
            .setContentIntent(Notifications.openAppIntent(ctx, "routine"))
            .build()
        Notifications.notify(ctx, Notifications.ID_ALARM_INFO, n)
    }
}
