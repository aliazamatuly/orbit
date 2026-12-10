package com.example.jarvis.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.ali.MainActivity

/** Точные срабатывания, которые работают при выключенном экране и в режиме сна телефона. */
object Exact {
    private fun am(context: Context) = context.getSystemService(AlarmManager::class.java)

    fun canExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am(context).canScheduleExactAlarms()

    fun set(context: Context, atMs: Long, pi: PendingIntent) {
        val am = am(context)
        try {
            if (canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        }
    }

    /** Самый надёжный вид: системный «будильник» (значок часов в строке состояния). */
    fun alarmClock(context: Context, atMs: Long, pi: PendingIntent) {
        val show = PendingIntent.getActivity(
            context, 7,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "routine"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        try {
            if (canExact(context)) {
                am(context).setAlarmClock(AlarmManager.AlarmClockInfo(atMs, show), pi)
                return
            }
        } catch (_: SecurityException) {
        }
        set(context, atMs, pi)
    }

    fun cancel(context: Context, pi: PendingIntent) = am(context).cancel(pi)
}
