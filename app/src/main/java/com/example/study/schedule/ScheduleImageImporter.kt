package com.example.study.schedule

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.study.data.local.WeekParity
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.max

data class DraftScheduleSlot(
    val tempId: Int,
    val courseCode: String,
    val courseName: String,
    val teacher: String,
    val room: String,
    val dayOfWeek: Int, // 1=Пн..7=Вс
    val startTime: String, // "HH:mm"
    val endTime: String,   // "HH:mm"
    val weeks: String,
    val weekParity: WeekParity?, // null = каждую неделю
    val uncertain: Boolean
) {
    fun startMinutes(): Int = parseMinutesOrDefault(startTime, 9 * 60)
    fun endMinutes(): Int = parseMinutesOrDefault(endTime, 10 * 60 + 30)

    private fun parseMinutesOrDefault(hhmm: String, fallback: Int): Int {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return fallback
        val h = parts[0].toIntOrNull() ?: return fallback
        val m = parts[1].toIntOrNull() ?: return fallback
        if (h !in 0..23 || m !in 0..59) return fallback
        return h * 60 + m
    }
}

object ScheduleImageImporter {

    fun loadAndResizeBase64Jpeg(context: Context, uri: Uri, maxSidePx: Int = 1600): Result<String> {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Не удалось прочитать выбранное изображение")

            val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Формат файла не распознан как изображение")

            val resized = scaleDownIfNeeded(original, maxSidePx)
            if (resized !== original) {
                original.recycle()
            }

            val out = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, 85, out)
            if (!resized.isRecycled) {
                resized.recycle()
            }

            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxSidePx: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxSidePx) return bitmap
        val ratio = maxSidePx.toFloat() / longest.toFloat()
        val targetW = max(1, (w * ratio).toInt())
        val targetH = max(1, (h * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    class GeminiHttpException(val code: Int, message: String) : IllegalStateException(message)

    private const val FALLBACK_MODEL = "gemini-flash-lite-latest"

    /**
     * Повторяет запрос, если сервер Gemini перегружен (HTTP 503/500/429):
     * до 3 попыток с паузой, затем одна попытка на облегчённой модели.
     * Вызывать только из фонового потока (Dispatchers.IO).
     */
    fun parseScheduleFromImageBase64(
        apiKey: String,
        modelName: String,
        base64Jpeg: String
    ): Result<List<DraftScheduleSlot>> {
        val primary = modelName.trim().ifEmpty { "gemini-flash-latest" }
        val plan = buildList {
            add(primary to 0L)
            add(primary to 5_000L)
            add(primary to 15_000L)
            if (primary != FALLBACK_MODEL) add(FALLBACK_MODEL to 3_000L)
        }
        var last: Result<List<DraftScheduleSlot>> = Result.failure(IllegalStateException("Нет ответа от Gemini"))
        for ((model, pauseMs) in plan) {
            if (pauseMs > 0) Thread.sleep(pauseMs)
            val res = parseScheduleOnce(apiKey, model, base64Jpeg)
            val err = res.exceptionOrNull() ?: return res
            // Если запасная модель недоступна, показываем исходную ошибку перегрузки
            if (model == FALLBACK_MODEL && model != primary) return last
            last = res
            val retryable = err is GeminiHttpException && err.code in setOf(429, 500, 503)
            if (!retryable) return last
        }
        return last
    }

    private fun parseScheduleOnce(
        apiKey: String,
        modelName: String,
        base64Jpeg: String
    ): Result<List<DraftScheduleSlot>> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ключ Gemini API не задан в Настройках"))
        }
        val effectiveModel = modelName.trim().ifEmpty { "gemini-flash-latest" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$effectiveModel:generateContent?key=$cleanKey"

        val prompt = """
            Извлеки учебное расписание со скриншота в строгий JSON без markdown-оформления.
            Правила чтения сетки:
            1) На скриншоте один блок занятия может занимать несколько часовых строк (например, блок с 8:00 до 10:00 — это ОДНА пара, а не две). Определяй startTime и endTime по верхней и нижней границам блока и шкале времени слева.
            2) dayOfWeek: 1=Понедельник, 2=Вторник, 3=Среда, 4=Четверг, 5=Пятница, 6=Суббота, 7=Воскресенье.
            3) startTime и endTime строго в формате "HH:mm" (24 часа, например "08:00", "10:00").
            4) weeks: строка диапазона недель, например "1-14" (если указано).
            5) weekParity: строго одно из "ALL", "EVEN", "ODD". Если пара идёт каждую неделю — "ALL".
            6) Если какое-то поле (время, день, код/название предмета, аудитория, недели) читается неоднозначно или смазано — поставь "uncertain": true.

            Верни только JSON-массив:
            [
              {
                "courseCode": "...",
                "courseName": "...",
                "teacher": "...",
                "room": "...",
                "dayOfWeek": 1,
                "startTime": "08:00",
                "endTime": "10:00",
                "weeks": "1-14",
                "weekParity": "ALL",
                "uncertain": false
              }
            ]
        """.trimIndent()

        return runCatching<List<DraftScheduleSlot>> {
            val url = URL(endpoint)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 30_000
                readTimeout = 180_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                            put(JSONObject().apply {
                                put("inline_data", JSONObject().apply {
                                    put("mime_type", "image/jpeg")
                                    put("data", base64Jpeg)
                                })
                            })
                        })
                    })
                })
            }.toString()

            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyJson)
                    writer.flush()
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val rawResponse = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                if (code !in 200..299) {
                    throw GeminiHttpException(code, formatHttpError(code, rawResponse))
                }

                val modelText = extractText(rawResponse)
                val cleanJson = stripCodeFences(modelText)
                parseDraftArray(cleanJson)
            } finally {
                conn.disconnect()
            }
        }.recoverCatching { err ->
            if (err is java.net.SocketTimeoutException) {
                throw IllegalStateException("Gemini слишком долго отвечает. Проверьте интернет и нажмите «Распознать» ещё раз.")
            }
            throw err
        }
    }

    private fun formatHttpError(code: Int, rawBody: String): String {
        return when (code) {
            500, 503 -> "Серверы Google Gemini сейчас перегружены (HTTP $code). Это не ошибка приложения: попробуйте ещё раз через несколько минут."
            429 -> "Превышен бесплатный лимит запросов Gemini API (HTTP 429). Подождите и повторите."
            401, 403 -> "Ошибка доступа Gemini API (HTTP $code). Проверьте ключ API."
            404 -> "Модель Gemini не найдена (HTTP 404). Проверьте название модели в Настройках."
            else -> "Ошибка сети или Gemini API (HTTP $code): ${rawBody.take(200)}"
        }
    }

    private fun extractText(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            sb.append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
        }
        return sb.toString()
    }

    private fun stripCodeFences(text: String): String {
        val t = text.trim()
        return if (t.startsWith("```")) {
            t.removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else t
    }

    private fun parseDraftArray(jsonText: String): List<DraftScheduleSlot> {
        val array = JSONArray(jsonText)
        val list = mutableListOf<DraftScheduleSlot>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val code = obj.optString("courseCode", "").trim()
            val name = obj.optString("courseName", "").trim()
            val teacher = obj.optString("teacher", "").trim()
            val room = obj.optString("room", "").trim()
            val day = obj.optInt("dayOfWeek", 1).coerceIn(1, 7)
            val start = normalizeTime(obj.optString("startTime", "09:00"), "09:00")
            val end = normalizeTime(obj.optString("endTime", "10:30"), "10:30")
            val weeks = obj.optString("weeks", "1-14").trim()
            val parity = when (obj.optString("weekParity", "ALL").trim().uppercase(Locale.ROOT)) {
                "EVEN" -> WeekParity.EVEN
                "ODD" -> WeekParity.ODD
                else -> null
            }
            val uncertain = obj.optBoolean("uncertain", false)

            list += DraftScheduleSlot(
                tempId = i + 1,
                courseCode = code,
                courseName = name.ifEmpty { code.ifEmpty { "Занятие" } },
                teacher = teacher,
                room = room,
                dayOfWeek = day,
                startTime = start,
                endTime = end,
                weeks = weeks,
                weekParity = parity,
                uncertain = uncertain
            )
        }
        return list
    }

    private fun normalizeTime(raw: String, fallback: String): String {
        val parts = raw.trim().split(":")
        if (parts.size != 2) return fallback
        val h = parts[0].toIntOrNull() ?: return fallback
        val m = parts[1].toIntOrNull() ?: return fallback
        if (h !in 0..23 || m !in 0..59) return fallback
        return String.format(Locale.ROOT, "%02d:%02d", h, m)
    }
}
