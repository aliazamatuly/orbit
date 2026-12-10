package com.example.jarvis.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.jarvis.data.JarvisDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val session = AlarmSession(ctx)
        when (intent.action) {
            AlarmController.ACTION_RING -> {
                val id = intent.getLongExtra(AlarmController.EXTRA_ALARM_ID, -1L)
                session.beginIfIdle()
                AlarmService.start(ctx, AlarmService.ACTION_START_RING)
                // Следующий звонок этого будильника (завтра или в следующий выбранный день)
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        JarvisDatabase.get(ctx).dao().getAlarm(id)?.let { AlarmController.schedule(ctx, it) }
                    } finally {
                        pending.finish()
                    }
                }
            }

            AlarmController.ACTION_SESSION_RING -> {
                if (session.active) AlarmService.start(ctx, AlarmService.ACTION_START_RING)
            }

            AlarmController.ACTION_SESSION_CHECK -> {
                if (session.phase == AlarmSession.WAIT_CHECK) AlarmService.start(ctx, AlarmService.ACTION_START_CHECK)
            }
        }
    }
}
