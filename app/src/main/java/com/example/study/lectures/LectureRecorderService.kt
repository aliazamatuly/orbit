package com.example.study.lectures

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.ali.R
import com.example.ali.AliApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Текущее состояние записи, видно из интерфейса. */
data class RecordingState(
    val isRecording: Boolean = false,
    val lectureId: Long = 0L,
    val courseName: String = "",
    val startedAtEpochMs: Long = 0L
)

object LectureRecording {
    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state

    internal fun set(value: RecordingState) {
        _state.value = value
    }

    fun start(context: Context, courseName: String) {
        val intent = Intent(context, LectureRecorderService::class.java)
            .setAction(LectureRecorderService.ACTION_START)
            .putExtra(LectureRecorderService.EXTRA_COURSE, courseName)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        val intent = Intent(context, LectureRecorderService::class.java)
            .setAction(LectureRecorderService.ACTION_STOP)
        context.startService(intent)
    }
}

/**
 * Записывает звук лекции в фоне (экран можно выключить).
 * Формат: AAC/M4A, моно 16 кГц, ~32 кбит/с — около 15 МБ за 1 час.
 */
class LectureRecorderService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recorder: MediaRecorder? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording(intent.getStringExtra(EXTRA_COURSE).orEmpty())
            ACTION_STOP -> stopRecording()
        }
        return START_NOT_STICKY
    }

    private fun startRecording(courseName: String) {
        if (LectureRecording.state.value.isRecording) return
        ensureChannel()
        val startedAt = System.currentTimeMillis()
        val notification = buildNotification(courseName)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        )

        val dir = File(filesDir, "lectures").apply { mkdirs() }
        val file = File(dir, "lecture_$startedAt.m4a")

        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(16_000)
            rec.setAudioEncodingBitRate(32_000)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
        } catch (e: Exception) {
            rec.release()
            stopSelfSafely()
            return
        }
        recorder = rec

        val app = application as AliApp
        scope.launch {
            val id = app.container.studyRepository.createLecture(courseName, startedAt, file.absolutePath)
            LectureRecording.set(RecordingState(true, id, courseName, startedAt))
        }
        LectureRecording.set(RecordingState(true, 0L, courseName, startedAt))
    }

    private fun stopRecording() {
        val current = LectureRecording.state.value
        val rec = recorder
        recorder = null
        if (rec != null) {
            runCatching { rec.stop() }
            rec.release()
        }
        LectureRecording.set(RecordingState())
        val durationSec = if (current.startedAtEpochMs > 0) (System.currentTimeMillis() - current.startedAtEpochMs) / 1000 else 0
        val app = application as AliApp
        scope.launch {
            app.container.studyRepository.finishLecture(current.startedAtEpochMs, durationSec)
            stopSelfSafely()
        }
    }

    private fun stopSelfSafely() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        recorder?.let { r ->
            runCatching { r.stop() }
            r.release()
        }
        recorder = null
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Запись лекции", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(courseName: String): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LectureRecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 2, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Идёт запись лекции")
            .setContentText(courseName.ifBlank { "Study" })
            .setOngoing(true)
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(openIntent)
            .addAction(0, "Остановить", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.study.lectures.START"
        const val ACTION_STOP = "com.example.study.lectures.STOP"
        const val EXTRA_COURSE = "course"
        private const val CHANNEL_ID = "study_lecture_recording"
        private const val NOTIFICATION_ID = 4242
    }
}
