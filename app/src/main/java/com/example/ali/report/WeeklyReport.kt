package com.example.ali.report

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ali.AliApp
import com.example.ali.budget.BudgetMath
import com.example.ali.hub.Hub
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.reminders.Notifications
import com.example.study.data.local.TaskStatus
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** «Итоги недели» в воскресенье около 20:00: деньги, еда, учёба, зал. */
object WeeklyReport {
    private const val WORK = "ali_weekly_report"
    private const val ID = 4100

    /** При запуске приложения: ставим, если ещё не стоит. */
    fun schedule(context: Context) = enqueue(context, ExistingWorkPolicy.KEEP)

    /** Из самого отчёта: следующий ставится в цепочку после текущего. */
    internal fun scheduleNext(context: Context) = enqueue(context, ExistingWorkPolicy.APPEND_OR_REPLACE)

    private fun enqueue(context: Context, policy: ExistingWorkPolicy) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(LocalTime.of(20, 0))
        if (!next.isAfter(now.plusMinutes(1))) next = next.plusWeeks(1)
        val delay = Duration.between(now, next).toMillis()
        val req = OneTimeWorkRequestBuilder<WeeklyReportWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, policy, req)
    }

    suspend fun text(context: Context): String {
        val app = context.applicationContext as AliApp
        val h = Hub.snapshot(app)
        val today = LocalDate.now()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val zone = ZoneId.systemDefault()
        val weekStartMs = monday.atStartOfDay(zone).toInstant().toEpochMilli()

        // Еда: среднее по дням, где что-то записано
        val food = app.caloriesContainer.repository
        val perDay = (0..(today.toEpochDay() - monday.toEpochDay())).map { i ->
            runCatching { food.foodsForDay(monday.toEpochDay() + i).first().sumOf { it.kcal } }.getOrDefault(0)
        }.filter { it > 0 }
        val avgKcal = if (perDay.isEmpty()) 0 else perDay.average().roundToInt()

        // Учёба
        val deadlines = runCatching { app.container.studyRepository.getAllDeadlinesOnce() }.getOrDefault(emptyList())
        val done = deadlines.count { it.status == TaskStatus.DONE && (it.completedAtEpochMs ?: 0L) >= weekStartMs }

        // Зал: сколько разных дней с подходами
        val gymDays = runCatching {
            JarvisDatabase.get(app).dao().getSetsSince(monday.toEpochDay()).map { it.epochDay }.distinct().size
        }.getOrDefault(0)

        val b = h.budget
        return buildString {
            append("Деньги: ${BudgetMath.kzt(b.weekSpent)} из ${BudgetMath.kzt(b.weekLimit)}")
            append(if (b.weekLeft >= 0) ", осталось ${BudgetMath.kzt(b.weekLeft)}.\n" else ", перерасход ${BudgetMath.kzt(-b.weekLeft)}.\n")
            append(
                if (avgKcal > 0) "Еда: в среднем $avgKcal ккал в день при цели ${h.kcalGoal} (записано дней: ${perDay.size}).\n"
                else "Еда: за неделю ничего не записано.\n"
            )
            append("Учёба: сделано $done, просрочено ${h.overdue}, в ближайшие 7 дней ещё ${h.deadlinesThisWeek}.\n")
            append("Зал: $gymDays трен.")
        }
    }

    suspend fun send(context: Context) {
        val body = text(context)
        val n = NotificationCompat.Builder(context, Notifications.CH_INFO)
            .setSmallIcon(com.example.ali.R.drawable.ic_stat_jarvis)
            .setContentTitle("Итоги недели")
            .setContentText(body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(Notifications.openAppIntent(context))
            .setAutoCancel(true)
            .build()
        Notifications.notify(context, ID, n)
    }
}

class WeeklyReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { WeeklyReport.send(applicationContext) }
        WeeklyReport.scheduleNext(applicationContext)
        return Result.success()
    }
}
