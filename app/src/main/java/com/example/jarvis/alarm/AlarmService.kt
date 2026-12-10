package com.example.jarvis.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.ali.R
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.TimeText
import com.example.jarvis.reminders.Notifications
import java.time.LocalTime

/**
 * Играет звук будильника и следит за таймаутами.
 * RING: громко, пока не решишь примеры. Если 3 минуты без ответа: пауза 5 минут и снова.
 * CHECK: «ты не спишь?», на ответ 60 секунд, иначе снова полный звонок.
 */
class AlarmService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var mode: String? = null
    private lateinit var session: AlarmSession
    private lateinit var settings: AppSettings

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        session = AlarmSession(this)
        settings = AppSettings(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_RING -> startRing()
            ACTION_START_CHECK -> startCheck()
            ACTION_SOLVED -> onSolved()
            ACTION_CHECK_OK -> onCheckOk()
            else -> if (mode == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startRing() {
        if (mode == MODE_RING) {
            // Уже звоним. Повторный вызов startForeground обязателен после startForegroundService.
            goForeground("Подъём!", "Реши примеры, чтобы выключить")
            return
        }
        stopSound()
        handler.removeCallbacksAndMessages(null)
        mode = MODE_RING
        session.phase = AlarmSession.RINGING
        goForeground(
            title = if (session.missedRounds == 0) "Подъём!" else "Подъём! Попытка ${session.missedRounds + 1}",
            text = "Реши примеры, чтобы выключить"
        )
        playSound(loud = true)
        vibrate(strong = true)
        launchScreen()
        handler.postDelayed({ onRingTimeout() }, settings.ringMinutes * 60_000L)
    }

    private fun startCheck() {
        if (mode != null) {
            goForeground("Подъём!", "Реши примеры, чтобы выключить")
            return
        }
        mode = MODE_CHECK
        session.phase = AlarmSession.CHECKING
        goForeground(title = "Ты не спишь?", text = "Нажми «Я не сплю» в течение ${settings.checkWindowSeconds} секунд")
        playSound(loud = false)
        vibrate(strong = false)
        launchScreen()
        handler.postDelayed({ onCheckTimeout() }, settings.checkWindowSeconds * 1000L)
    }

    private fun onRingTimeout() {
        stopSound()
        session.missedRounds = session.missedRounds + 1
        session.totalMissed = session.totalMissed + 1
        FallbackSms.maybeSend(this, session)
        session.phase = AlarmSession.WAIT_RETRY
        val retry = settings.retryMinutes
        AlarmController.scheduleSessionRing(this, retry * 60_000L)
        val at = LocalTime.now().plusMinutes(retry.toLong())
        info("Будильник не выключен", "Позвоню снова в ${TimeText.hm(at.hour * 60 + at.minute)}. Так будет, пока не встанешь.")
        finishService()
    }

    private fun onCheckTimeout() {
        stopSound()
        session.missedRounds = session.missedRounds + 1
        session.totalMissed = session.totalMissed + 1
        FallbackSms.maybeSend(this, session)
        mode = null
        startRing() // уснул снова: полный звонок
    }

    private fun onSolved() {
        if (session.phase != AlarmSession.RINGING) {
            if (mode == null) stopSelf()
            return
        }
        stopSound()
        session.checksPassed = 0
        session.missedRounds = 0
        if (settings.requiredChecks == 0) {
            complete()
        } else {
            session.phase = AlarmSession.WAIT_CHECK
            AlarmController.scheduleSessionCheck(this, settings.checkIntervalMinutes * 60_000L)
        }
        finishService()
    }

    private fun onCheckOk() {
        if (session.phase != AlarmSession.CHECKING) {
            if (mode == null) stopSelf()
            return
        }
        stopSound()
        session.checksPassed = session.checksPassed + 1
        if (session.checksPassed >= settings.requiredChecks) {
            complete()
        } else {
            session.phase = AlarmSession.WAIT_CHECK
            AlarmController.scheduleSessionCheck(this, settings.checkIntervalMinutes * 60_000L)
        }
        finishService()
    }

    private fun complete() {
        if (!session.isTest) AlarmStats(this).record(cleanWake = session.totalMissed == 0)
        session.finish()
        AlarmController.cancelSession(this)
        Notifications.cancel(this, Notifications.ID_ALARM_INFO)
    }

    private fun finishService() {
        mode = null
        handler.removeCallbacksAndMessages(null)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        super.onDestroy()
    }

    // ---------- Звук, вибрация, уведомление ----------

    private fun screenIntent(): PendingIntent = PendingIntent.getActivity(
        this, 1,
        Intent(this, AlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun goForeground(title: String, text: String) {
        val n: Notification = NotificationCompat.Builder(this, Notifications.CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(screenIntent())
            .setFullScreenIntent(screenIntent(), true)
            .build()
        try {
            ServiceCompat.startForeground(
                this, Notifications.ID_ALARM, n,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            )
        } catch (_: Exception) {
            // Если система не дала запустить фоновый сервис, хотя бы покажем уведомление
            Notifications.notify(this, Notifications.ID_ALARM, n)
        }
    }

    private fun launchScreen() {
        try {
            startActivity(
                Intent(this, AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (_: Exception) {
            // На Android 10+ это может быть запрещено, тогда экран откроет полноэкранное уведомление
        }
    }

    private fun info(title: String, text: String) {
        val n = NotificationCompat.Builder(this, Notifications.CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(screenIntent())
            .build()
        Notifications.notify(this, Notifications.ID_ALARM_INFO, n)
    }

    private fun playSound(loud: Boolean) {
        val am = getSystemService(AudioManager::class.java)
        // Телефон на беззвучном и в настройках «только вибрация»: звук не включаем
        if (settings.alarmWhenSilent == "vibrate" && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        try {
            if (session.savedVolume < 0) session.savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = if (loud) max else (max * 0.6).toInt().coerceAtLeast(1)
            // Нарастание: начинаем с 40% и за ~40 секунд доходим до максимума.
            // На повторных раундах сразу громко.
            val ramp = loud && settings.volumeRamp && session.totalMissed == 0
            val startVol = if (ramp) (max * 0.4).toInt().coerceAtLeast(1) else target
            am.setStreamVolume(AudioManager.STREAM_ALARM, startVol, 0)
            if (ramp) {
                var v = startVol
                val step = object : Runnable {
                    override fun run() {
                        if (mode != MODE_RING || v >= max) return
                        v += 1
                        try {
                            am.setStreamVolume(AudioManager.STREAM_ALARM, v, 0)
                        } catch (_: Exception) {
                        }
                        handler.postDelayed(this, 40_000L / (max - startVol).coerceAtLeast(1))
                    }
                }
                handler.postDelayed(step, 3_000L)
            }
        } catch (_: Exception) {
        }

        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(this@AlarmService, uri)
                isLooping = true
                setWakeMode(this@AlarmService, PowerManager.PARTIAL_WAKE_LOCK)
                prepare()
                start()
            }
        } catch (_: Exception) {
            player?.release()
            player = null
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = attrs
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
        }
    }

    private fun vibrate(strong: Boolean) {
        val v: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ContextCompat.getSystemService(this, Vibrator::class.java)
        }
        vibrator = v
        val pattern = if (strong) longArrayOf(0, 900, 400, 900, 400) else longArrayOf(0, 300, 1200)
        try {
            @Suppress("DEPRECATION")
            v?.vibrate(
                VibrationEffect.createWaveform(pattern, 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        } catch (_: Exception) {
        }
    }

    private fun stopSound() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null
        ringtone?.stop()
        ringtone = null
        vibrator?.cancel()
        vibrator = null
        val saved = session.savedVolume
        if (saved >= 0) {
            try {
                getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
            } catch (_: Exception) {
            }
            session.savedVolume = -1
        }
    }

    companion object {
        const val ACTION_START_RING = "com.example.jarvis.alarm.START_RING"
        const val ACTION_START_CHECK = "com.example.jarvis.alarm.START_CHECK"
        const val ACTION_SOLVED = "com.example.jarvis.alarm.SOLVED"
        const val ACTION_CHECK_OK = "com.example.jarvis.alarm.CHECK_OK"
        private const val MODE_RING = "ring"
        private const val MODE_CHECK = "check"

        fun start(context: Context, action: String) {
            val i = Intent(context, AlarmService::class.java).setAction(action)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Exception) {
                try {
                    context.startService(i)
                } catch (_: Exception) {
                }
            }
        }

        /** Команды из экрана будильника (приложение на переднем плане, обычный startService). */
        fun send(context: Context, action: String) {
            try {
                context.startService(Intent(context, AlarmService::class.java).setAction(action))
            } catch (_: Exception) {
            }
        }
    }
}
