package com.example.study.lectures

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.example.ali.R
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.ali.AliApp
import com.example.study.ai.GeminiClient
import org.json.JSONObject
import java.io.File

/**
 * Обработка лекции в фоне: загрузка аудио в Gemini → расшифровка → конспект и «что будет на экзамене».
 * Работает через WorkManager, поэтому не прерывается, если свернуть приложение.
 */
class LectureProcessWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AliApp ?: return Result.failure()
        val id = inputData.getLong(KEY_ID, 0L)
        val repo = app.container.studyRepository
        // Долгая работа (загрузка + расшифровка может идти дольше 10 минут) — показываем уведомление
        runCatching { setForeground(foregroundInfo()) }
        val ok = repo.processLecture(id)
        return if (ok) Result.success() else Result.failure()
    }

    private fun foregroundInfo(): ForegroundInfo {
        val channelId = "study_lecture_processing"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Обработка лекций", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Gemini делает конспект лекции")
            .setContentText("Это может занять несколько минут")
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(5151, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(5151, notification)
        }
    }

    companion object {
        const val KEY_ID = "lecture_id"

        fun enqueue(context: Context, lectureId: Long) {
            val request = OneTimeWorkRequestBuilder<LectureProcessWorker>()
                .setInputData(workDataOf(KEY_ID to lectureId))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("lecture_$lectureId", ExistingWorkPolicy.REPLACE, request)
        }
    }
}

data class LectureAnalysis(
    val transcript: String,
    val title: String,
    val summary: String,
    val examFocus: String
)

object LectureAnalyzer {

    /** Вызывать только из фонового потока. */
    fun analyze(apiKey: String, model: String, audio: File, courseName: String): kotlin.Result<LectureAnalysis> = runCatching {
        if (!audio.exists() || audio.length() < 1_000) {
            throw IllegalStateException("Аудиофайл пустой: запись не получилась")
        }
        val fileUri = GeminiClient.uploadFile(apiKey, audio, "audio/mp4", audio.name).getOrThrow()

        // 1) Дословная расшифровка
        val transcriptPrompt = """
            Это аудиозапись университетской лекции${if (courseName.isNotBlank()) " по предмету «$courseName»" else ""}.
            Сделай полную расшифровку речи преподавателя на языке оригинала (английский, русский или смешанный — как говорят).
            Не переводи. Убери слова-паразиты и повторы, но сохрани весь смысл, термины, формулы, примеры и числа.
            Разбей текст на абзацы. Если преподаватель явно говорит что-то вроде «это будет на экзамене», «это важно», «запомните» —
            отметь такое место пометкой [ВАЖНО]. Если слышно, что говорят студенты, помечай их реплики «Студент:».
            Верни только текст расшифровки.
        """.trimIndent()
        val transcript = GeminiClient.generate(
            apiKey = apiKey,
            modelName = model,
            parts = listOf(GeminiClient.textPart(transcriptPrompt), GeminiClient.filePart("audio/mp4", fileUri)),
            jsonResponse = false,
            readTimeoutMs = 540_000
        ).getOrThrow()
        if (transcript.isBlank()) throw IllegalStateException("Gemini вернул пустую расшифровку. Возможно, на записи почти не слышно речь.")

        // 2) Конспект и прогноз по экзамену из расшифровки
        val notesPrompt = """
            Ниже расшифровка лекции${if (courseName.isNotBlank()) " по предмету «$courseName»" else ""}.
            Подготовь материалы для студента на РУССКОМ языке, но термины и определения оставляй также в оригинале (в скобках).
            Верни JSON-объект:
            {
              "title": "тема лекции, коротко",
              "summary": "конспект: главные идеи по пунктам (каждый пункт с новой строки, начинай с «• »), ключевые определения и формулы, примеры",
              "examFocus": "что с высокой вероятностью будет на квизе/мидтерме/экзамене и почему (акценты преподавателя, пометки [ВАЖНО], повторы, задачи на доске). Затем 5–10 вероятных вопросов в стиле экзамена, пронумерованных. Каждый пункт с новой строки."
            }

            Расшифровка:
            $transcript
        """.trimIndent()
        val notesJson = GeminiClient.generate(
            apiKey = apiKey,
            modelName = model,
            parts = listOf(GeminiClient.textPart(notesPrompt)),
            jsonResponse = true,
            readTimeoutMs = 300_000
        ).getOrThrow()
        val o = JSONObject(notesJson)
        LectureAnalysis(
            transcript = transcript,
            title = o.optString("title", "").trim(),
            summary = o.optString("summary", "").trim(),
            examFocus = o.optString("examFocus", "").trim()
        )
    }
}
