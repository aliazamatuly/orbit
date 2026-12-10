package com.example.study.outlook

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ParsedEmailAction(
    val isReschedule: Boolean,
    val courseName: String,
    val taskTitle: String,
    val newDueAtEpochMs: Long?,
    val summary: String
)

object GeminiEmailParser {

    fun parseEmailText(
        apiKey: String,
        modelName: String,
        emailText: String
    ): Result<ParsedEmailAction> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("Не задан бесплатный Gemini API ключ в Настройках"))
        }
        val cleanText = emailText.trim()
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("Пустой текст письма"))
        }

        val effectiveModel = modelName.trim().ifEmpty { "gemini-flash-latest" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$effectiveModel:generateContent?key=$cleanKey"

        val prompt = """
            Проанализируй текст уведомления или письма от преподавателя/университета.
            Определи:
            1) Есть ли перенос срока задания/экзамена/пары ("перенос", "reschedule", "moved", "postponed", "new deadline", "новая дата").
            2) Какой предмет (courseName). Если не указан явно, напиши "Общее".
            3) Краткое название задания/события (taskTitle).
            4) Новая дата и время в формате ISO local "yyyy-MM-dd'T'HH:mm" (если дата есть; если время не указано, используй 23:59; если даты нет — null).
            5) Короткое пояснение на русском языке (summary).

            Верни строго JSON без markdown-оформления:
            {"isReschedule": true, "courseName": "...", "taskTitle": "...", "newDateIso": "2026-12-20T23:59", "summary": "..."}

            Текст письма:
            $cleanText
        """.trimIndent()

        return runCatching {
            val url = URL(endpoint)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 30_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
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
                    throw IllegalStateException("Gemini HTTP $code: $rawResponse")
                }

                val modelText = extractTextFromGeminiResponse(rawResponse)
                val cleanJson = stripCodeFences(modelText)
                val obj = JSONObject(cleanJson)

                val isReschedule = obj.optBoolean("isReschedule", false)
                val courseName = obj.optString("courseName", "Общее").trim().ifEmpty { "Общее" }
                val taskTitle = obj.optString("taskTitle", "Задание из письма").trim().ifEmpty { "Задание из письма" }
                val summary = obj.optString("summary", "").trim()
                val newDateIso = if (obj.isNull("newDateIso")) "" else obj.optString("newDateIso", "").trim()
                val epochMs = parseIsoDateTime(newDateIso)

                ParsedEmailAction(
                    isReschedule = isReschedule,
                    courseName = courseName,
                    taskTitle = taskTitle,
                    newDueAtEpochMs = epochMs,
                    summary = summary
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun extractTextFromGeminiResponse(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val txt = parts.optJSONObject(i)?.optString("text", "") ?: ""
            if (txt.isNotEmpty()) sb.append(txt)
        }
        return sb.toString()
    }

    private fun stripCodeFences(text: String): String {
        val trimmed = text.trim()
        if (trimmed.startsWith("```")) {
            return trimmed
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
        return trimmed
    }

    private fun parseIsoDateTime(iso: String): Long? {
        if (iso.isBlank() || iso.equals("null", ignoreCase = true)) return null
        val zone = ZoneId.systemDefault()
        return try {
            if (iso.length >= 16) {
                val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
                val ldt = LocalDateTime.parse(iso.take(16), fmt)
                ldt.atZone(zone).toInstant().toEpochMilli()
            } else if (iso.length >= 10) {
                val ld = LocalDate.parse(iso.take(10), DateTimeFormatter.ISO_LOCAL_DATE)
                ld.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
            } else {
                Instant.parse(iso).toEpochMilli()
            }
        } catch (_: Exception) {
            null
        }
    }
}
