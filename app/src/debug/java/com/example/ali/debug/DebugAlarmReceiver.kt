package com.example.ali.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.alarm.AlarmSession
import com.example.jarvis.core.AppSettings
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Разовый подъём на время hour:minute: полный сценарий будильника Jarvis
 * (звонок, примеры, повтор каждые retry минут, пока не решишь). Только в отладочной сборке.
 */
class DebugAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hour = intent.getIntExtra("hour", -1)
        val minute = intent.getIntExtra("minute", -1)
        if (hour !in 0..23 || minute !in 0..59) return
        val retry = intent.getIntExtra("retry", -1)
        if (retry > 0) AppSettings(context).retryMinutes = retry
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(hour, minute)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val atMs = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val s = AlarmSession(context)
        s.finish()
        s.beginIfIdle()
        AlarmController.scheduleSessionRing(context, atMs - System.currentTimeMillis())
        Log.i("OrbitDebugAlarm", "wake at $at retry=${AppSettings(context).retryMinutes}")
    }
}
