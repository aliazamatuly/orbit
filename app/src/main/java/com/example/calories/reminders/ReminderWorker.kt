package com.example.calories.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ali.AliApp
import com.example.ali.MainActivity
import com.example.ali.R
import com.example.calories.domain.WeeklyStats
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Проверяет раз в час и мягко напоминает:
 * обед не записан (14–16), мало воды (20–22), пора взвеситься (8–10, раз в неделю),
 * итоги недели (воскресенье 19–22).
 */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AliApp
        val settings = app.caloriesContainer.settings
        if (!settings.remindersEnabled.value) return Result.success()
        val repo = app.caloriesContainer.repository
        val goals = settings.goals.value
        val now = LocalDateTime.now()
        val today = LocalDate.now()
        val todayDay = today.toEpochDay()
        val hour = now.hour

        val foods = repo.foodsForDay(todayDay).first()
        val water = repo.waterForDay(todayDay).first()
        val weights = repo.weights().first()

        // Итоги недели
        if (today.dayOfWeek == DayOfWeek.SUNDAY && hour in 19..21 && settings.markOnce("weekly", todayDay)) {
            val totals = repo.dailyTotals(todayDay - 14).first()
            val text = WeeklyStats.compute(totals, weights, todayDay, goals).summary(goals)
            settings.saveWeeklySummary(text)
            notify(ID_WEEKLY, "Итоги недели", text, camera = false)
            return Result.success()
        }

        // Обед
        if (hour in 14..15) {
            val zone = ZoneId.systemDefault()
            val since11 = foods.any {
                Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalTime().hour >= 11
            }
            if (!since11 && settings.markOnce("lunch", todayDay)) {
                notify(ID_LUNCH, "Обед записал?", "Сфоткай тарелку, это 10 секунд.", camera = true)
            }
        }

        // Вода
        if (hour in 20..21 && water < goals.waterMl * 0.6 && settings.markOnce("water", todayDay)) {
            notify(ID_WATER, "Мало воды сегодня", "Выпито $water из ${goals.waterMl} мл. Стакан воды сейчас?", camera = false)
        }

        // Взвешивание
        val lastWeigh = weights.lastOrNull()?.day
        if (hour in 8..9 && (lastWeigh == null || todayDay - lastWeigh >= 7) && settings.markOnce("weigh", todayDay)) {
            notify(ID_WEIGH, "Пора взвеситься", "Утром, до еды. Запиши вес во вкладке «Прогресс».", camera = false)
        }
        return Result.success()
    }

    private fun notify(id: Int, title: String, text: String, camera: Boolean) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, id,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_FOOD)
                if (camera) action = MainActivity.ACTION_CAMERA
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_food)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (e: SecurityException) {
        }
    }

    companion object {
        private const val CHANNEL = "food_reminders"
        private const val WORK = "calories_reminders"
        private const val ID_LUNCH = 101
        private const val ID_WATER = 102
        private const val ID_WEIGH = 103
        private const val ID_WEEKLY = 104

        fun ensureChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Напоминания", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }

        fun schedule(ctx: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            if (enabled) {
                wm.enqueueUniquePeriodicWork(
                    WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.HOURS).build()
                )
            } else {
                wm.cancelUniqueWork(WORK)
            }
        }
    }
}
