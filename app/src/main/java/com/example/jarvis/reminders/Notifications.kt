package com.example.jarvis.reminders

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.example.ali.MainActivity

object Notifications {
    const val CH_ALARM = "alarm"
    const val CH_REMINDER = "reminders"
    const val CH_INFO = "info"
    const val CH_FOCUS = "focus"

    const val ID_ALARM = 1
    const val ID_ALARM_INFO = 2
    const val ID_FOCUS = 3
    const val ID_SUMMARY = 4
    fun reminderId(reminderId: Long): Int = 1000 + reminderId.toInt()

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_ALARM, "Будильник", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Звонок будильника и проверки «ты не спишь?»"
                    setSound(null, null) // звук играет сам сервис будильника
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CH_REMINDER, "Напоминания", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Сон, витамины, вода, дела, учёба, зал"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CH_INFO, "Сводки", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Утренняя сводка и сообщения Jarvis"
                },
                NotificationChannel(CH_FOCUS, "Таймер учёбы", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Обратный отсчёт учебного блока"
                }
            )
        )
    }

    fun openAppIntent(context: Context, tab: String? = null): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (tab != null) i.putExtra(MainActivity.EXTRA_TAB, tab)
        i.putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_JARVIS)
        return PendingIntent.getActivity(
            context, tab?.hashCode() ?: 0, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    @SuppressLint("MissingPermission")
    fun notify(context: Context, id: Int, n: Notification) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        try {
            nm.notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)
}
