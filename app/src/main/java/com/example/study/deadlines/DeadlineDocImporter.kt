package com.example.study.deadlines

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.study.ai.GeminiClient
import com.example.study.data.local.TaskType
import com.example.study.domain.AutoImportanceClassifier
import com.example.study.schedule.ScheduleImageImporter
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Черновик дедлайна, распознанный из course outline. Сохраняется только после проверки. */
data class DraftDeadline(
    val tempId: Int,
    val title: String,
    val courseName: String,
    val dueAtEpochMs: Long?,
    val week: Int?,
    val taskType: TaskType,
    val importance: Int,
    val weight: String,
    val notes: String,
    val uncertain: Boolean
)

/** Выбранный файл, подготовленный к отправке в Gemini. */
data class PreparedDocument(
    val mimeType: String,
    val base64: String,
    val displayName: String,
    val isImage: Boolean
)

object DeadlineDocImporter {

    private const val MAX_PDF_BYTES = 15 * 1024 * 1024

    fun prepareDocument(context: Context, uri: Uri): Result<PreparedDocument> = runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "файл"
        if (mime == "application/pdf" || name.lowercase(Locale.ROOT).endsWith(".pdf")) {
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Не удалось прочитать PDF")
            if (bytes.size > MAX_PDF_BYTES) {
                throw IllegalStateException("PDF больше 15 МБ. Сделайте скриншоты нужных страниц.")
            }
            PreparedDocument("application/pdf", Base64.encodeToString(bytes, Base64.NO_WRAP), name, isImage = false)
        } else {
            val b64 = ScheduleImageImporter.loadAndResizeBase64Jpeg(context, uri, 2000).getOrThrow()
            PreparedDocument("image/jpeg", b64, name, isImage = true)
        }
    }

    /**
     * Распознаёт мидтермы, финальные экзамены, задания и квизы из outline.
     * semesterWeek1Monday нужен, чтобы перевести «Week 8» в конкретную дату.
     */
    fun parseDeadlines(
        apiKey: String,
        modelName: String,
        document: PreparedDocument,
        courseHint: String,
        semesterWeek1Monday: LocalDate?
    ): Result<List<DraftDeadline>> {
        val today = LocalDate.now()
        val prompt = """
            Ты помогаешь студенту университета. На изображении или в PDF — course outline / syllabus / assessment plan / объявление.
            Найди ВСЕ оцениваемые события с датой или неделей: midterm, final exam, quiz, test, assignment, project, presentation, lab report, final assignment.
            Сегодня ${today}. Если год не указан, выбирай ближайшую будущую дату относительно сегодняшнего дня.
            ${if (courseHint.isNotBlank()) "Предмет по умолчанию: $courseHint." else ""}

            Для каждого события верни объект:
            - "title": короткое название на языке оригинала, например "Midterm Exam", "Assignment 1", "Final Exam".
            - "courseName": код и/или название предмета, если видно (например "AIT201 Applied Machine Learning"), иначе "".
            - "date": дата и время "yyyy-MM-dd'T'HH:mm" (если время не указано — "23:59"), или null, если указана только неделя или даты нет.
            - "week": номер учебной недели (целое), если указан, иначе null.
            - "type": одно из "EXAM" (midterm, final, exam, test, quiz), "PROJECT" (project, final assignment, presentation, report), "LAB" (lab, assignment, homework).
            - "weight": вес в оценке, например "30%", иначе "".
            - "notes": коротко важные детали (формат, аудитория, что сдавать), иначе "".
            - "uncertain": true, если дата/неделя читается неоднозначно.

            Верни только JSON-массив таких объектов. Если ничего не найдено — пустой массив [].
        """.trimIndent()

        return GeminiClient.generate(
            apiKey = apiKey,
            modelName = modelName,
            parts = listOf(GeminiClient.textPart(prompt), GeminiClient.inlinePart(document.mimeType, document.base64))
        ).mapCatching { json -> parseArray(json, courseHint, semesterWeek1Monday) }
    }

    /** Дата для события, у которого известна только неделя: пятница этой недели, 23:59. */
    fun dateFromWeek(week: Int, semesterWeek1Monday: LocalDate): Long =
        semesterWeek1Monday.plusWeeks((week - 1).toLong()).plusDays(4)
            .atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun parseArray(json: String, courseHint: String, week1Monday: LocalDate?): List<DraftDeadline> {
        val arr = JSONArray(json.ifBlank { "[]" })
        val out = mutableListOf<DraftDeadline>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim()
            if (title.isEmpty()) continue
            val course = o.optString("courseName", "").trim().ifEmpty { courseHint.trim() }
            val week = if (o.isNull("week")) null else o.optInt("week", 0).takeIf { it in 1..30 }
            val rawDate = if (o.isNull("date")) "" else o.optString("date", "").trim()
            val parsedDate = parseDate(rawDate)
            val due = parsedDate ?: if (week != null && week1Monday != null) dateFromWeek(week, week1Monday) else null
            val type = when (o.optString("type", "").uppercase(Locale.ROOT)) {
                "EXAM" -> TaskType.EXAM
                "PROJECT" -> TaskType.PROJECT
                else -> TaskType.LAB
            }
            val notes = o.optString("notes", "").trim()
            val weight = o.optString("weight", "").trim()
            val classified = AutoImportanceClassifier.classify(
                title = title,
                notes = notes,
                dueAtEpochMs = due ?: (System.currentTimeMillis() + 30L * 86_400_000L)
            )
            val weightNum = weight.filter { it.isDigit() }.toIntOrNull() ?: 0
            val importance = when {
                type == TaskType.EXAM || weightNum >= 25 -> 3
                weightNum >= 10 || type == TaskType.PROJECT -> maxOf(2, classified.importance)
                else -> classified.importance
            }.coerceIn(1, 3)
            out += DraftDeadline(
                tempId = i + 1,
                title = title,
                courseName = course,
                dueAtEpochMs = due,
                week = week,
                taskType = type,
                importance = importance,
                weight = weight,
                notes = notes,
                uncertain = o.optBoolean("uncertain", false) || due == null || (parsedDate == null && week != null)
            )
        }
        return out.sortedBy { it.dueAtEpochMs ?: Long.MAX_VALUE }
    }

    private fun parseDate(raw: String): Long? {
        if (raw.isBlank() || raw.equals("null", true)) return null
        val zone = ZoneId.systemDefault()
        return runCatching {
            if (raw.length >= 16) {
                LocalDateTime.parse(raw.take(16), DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
                    .atZone(zone).toInstant().toEpochMilli()
            } else {
                LocalDate.parse(raw.take(10)).atTime(LocalTime.of(23, 59)).atZone(zone).toInstant().toEpochMilli()
            }
        }.getOrNull()
    }
}
