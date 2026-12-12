package com.example.ali

import android.app.Application
import com.example.ali.budget.BudgetRepository
import com.example.ali.budget.BudgetWidget
import com.example.calories.reminders.ReminderWorker
import com.example.jarvis.core.AppSettings
import com.example.jarvis.data.Defaults
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.reminders.Notifications
import com.example.study.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Одно приложение вместо четырёх. У каждой вкладки своя база (study, jarvis.db, calories.db, budget.db),
 * так проще и безопаснее: изменения в одной вкладке не ломают данные другой.
 */
class AliApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Учёба (бывшее приложение Study). Имя `container` оставлено, чтобы код Учёбы не менять. */
    lateinit var container: AppContainer
        private set

    /** Еда (бывшее приложение КБЖУ). */
    lateinit var caloriesContainer: com.example.calories.AppContainer
        private set

    /** Бюджет на неделю. */
    val budget: BudgetRepository by lazy { BudgetRepository(this) }

    override fun onCreate() {
        super.onCreate()

        // Учёба
        container = AppContainer(this)
        com.example.study.reminders.ReminderScheduler.ensureNotificationChannel(this)
        com.example.study.reminders.ReminderScheduler.schedulePeriodicIcalSync(this)

        // Еда
        caloriesContainer = com.example.calories.AppContainer(this)
        ReminderWorker.schedule(this, caloriesContainer.settings.remindersEnabled.value)

        // Jarvis
        Notifications.createChannels(this)

        appScope.launch {
            val deadlines = container.studyRepository.getAllDeadlinesOnce()
            com.example.study.reminders.ReminderScheduler.scheduleDeadlinesReminders(this@AliApp, deadlines)
        }
        appScope.launch {
            seedJarvisIfNeeded()
            com.example.jarvis.reminders.ReminderScheduler.rescheduleEverything(this@AliApp)
        }
        appScope.launch {
            budget.seedIfNeeded()
            BudgetWidget.refresh(this@AliApp)
        }

        // Резервная копия раз в день и «Итоги недели» по воскресеньям
        com.example.ali.backup.AliBackup.schedule(this)
        com.example.ali.digest.Digest.schedule(this)
        com.example.ali.report.WeeklyReport.schedule(this)
    }

    private suspend fun seedJarvisIfNeeded() {
        val settings = AppSettings(this)
        if (settings.seeded) return
        val dao = JarvisDatabase.get(this).dao()
        if (dao.reminderCount() == 0) Defaults.reminders.forEach { dao.upsertReminder(it) }
        if (dao.getAlarms().isEmpty()) dao.upsertAlarm(Defaults.alarm)
        settings.seeded = true
    }
}
