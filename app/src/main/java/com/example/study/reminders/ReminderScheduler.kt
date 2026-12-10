package com.example.study.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.Manifest
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ali.R
import com.example.ali.AliApp
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.TaskStatus
import com.example.study.util.DateTimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object ReminderScheduler {

    const val CHANNEL_ID = "study_deadlines_channel"
    private const val PERIODIC_ICAL_WORK = "study_periodic_ical_sync"
    private val OFFSETS_DAYS = listOf(5L, 3L, 1L, 0L)
    private val REPEAT_INDEX_RANGE = 0..1

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Напоминания о дедлайнах",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Уведомления за 5, 3, 1 день и в день дедлайна"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildRequestCode(deadlineId: Long, daysBefore: Long, repeatIdx: Int): Int {
        return ((deadlineId * 100L) + (daysBefore * 10L) + repeatIdx).toInt()
    }

    fun cancelDeadlinesReminders(context: Context, deadlines: List<DeadlineEntity>) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        deadlines.forEach { deadline ->
            OFFSETS_DAYS.forEach { daysBefore ->
                REPEAT_INDEX_RANGE.forEach { idx ->
                    val requestCode = buildRequestCode(deadline.id, daysBefore, idx)
                    val intent = Intent(context, ReminderAlarmReceiver::class.java)
                    val existing = PendingIntent.getBroadcast(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (existing != null) {
                        alarmManager.cancel(existing)
                        existing.cancel()
                    }
                }
            }
        }
    }

    fun scheduleDeadlinesReminders(context: Context, deadlines: List<DeadlineEntity>) {
        ensureNotificationChannel(context)
        cancelDeadlinesReminders(context, deadlines)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        deadlines.filter { it.status != TaskStatus.DONE }.forEach { deadline ->
            val dueDate = Instant.ofEpochMilli(deadline.dueAtEpochMs).atZone(zone).toLocalDate()

            OFFSETS_DAYS.forEach { daysBefore ->
                val triggerDate = dueDate.minusDays(daysBefore)
                val baseTriggerMs = if (daysBefore == 0L) {
                    deadline.dueAtEpochMs
                } else {
                    triggerDate.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli()
                }

                val repeats = if (deadline.importance == 3) listOf(0L, 6L * 3600_000L) else listOf(0L)

                repeats.forEachIndexed { idx, extraOffsetMs ->
                    val triggerAt = baseTriggerMs + extraOffsetMs
                    if (triggerAt > now) {
                        val requestCode = buildRequestCode(deadline.id, daysBefore, idx)
                        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                            putExtra(ReminderAlarmReceiver.EXTRA_TITLE, deadline.title)
                            putExtra(
                                ReminderAlarmReceiver.EXTRA_TEXT,
                                "${deadline.courseName} · срок ${DateTimeFormatters.formatDateTime(deadline.dueAtEpochMs)}"
                            )
                            putExtra(ReminderAlarmReceiver.EXTRA_NOTIF_ID, requestCode)
                        }
                        val pendingIntent = PendingIntent.getBroadcast(
                            context,
                            requestCode,
                            intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        scheduleExactOrInexact(alarmManager, triggerAt, pendingIntent)
                    }
                }
            }
        }
    }

    /** Одиночное уведомление в заданное время (например, конец «помидора»). */
    fun scheduleOneShot(context: Context, requestCode: Int, atMs: Long, title: String, text: String) {
        ensureNotificationChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = "study.oneshot.$requestCode"
            putExtra(ReminderAlarmReceiver.EXTRA_TITLE, title)
            putExtra(ReminderAlarmReceiver.EXTRA_TEXT, text)
            putExtra(ReminderAlarmReceiver.EXTRA_NOTIF_ID, requestCode)
        }
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrInexact(alarmManager, atMs, pi)
    }

    fun cancelOneShot(context: Context, requestCode: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply { action = "study.oneshot.$requestCode" }
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun scheduleExactOrInexact(
        alarmManager: AlarmManager,
        triggerAtMs: Long,
        pendingIntent: PendingIntent
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
        }
    }

    fun schedulePeriodicIcalSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<IcalSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_ICAL_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.ensureNotificationChannel(context)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Дедлайн Study"
        val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, (System.currentTimeMillis() % 100000).toInt())

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.putExtra("section", "study")
        val contentPendingIntent = if (launchIntent != null) {
            PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else null

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply {
                if (contentPendingIntent != null) setContentIntent(contentPendingIntent)
            }
            .build()

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (canNotify) {
            runCatching {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            }
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val app = context.applicationContext as? AliApp ?: return
            CoroutineScope(Dispatchers.IO).launch {
                val deadlines = app.container.studyRepository.getAllDeadlinesOnce()
                ReminderScheduler.scheduleDeadlinesReminders(context, deadlines)
                ReminderScheduler.schedulePeriodicIcalSync(context)
            }
        }
    }
}

class IcalSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AliApp ?: return Result.failure()
        val outcome = app.container.studyRepository.syncIcalNow()
        return if (outcome.isSuccess) Result.success() else Result.retry()
    }
}
