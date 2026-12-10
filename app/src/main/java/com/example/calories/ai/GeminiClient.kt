package com.example.calories.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * Клиент Gemini API (generateContent) с повторами при перегрузке серверов.
 * Вызывать только из фонового потока (Dispatchers.IO).
 */
object GeminiClient {

    const val DEFAULT_MODEL = "gemini-flash-latest"
    private const val FALLBACK_MODEL = "gemini-flash-lite-latest"

    class GeminiHttpException(val code: Int, message: String) : IllegalStateException(message)

    fun textPart(text: String): JSONObject = JSONObject().put("text", text)

    fun inlinePart(mimeType: String, base64Data: String): JSONObject =
        JSONObject().put(
            "inline_data",
            JSONObject().put("mime_type", mimeType).put("data", base64Data)
        )

    /**
     * Отправляет запрос и возвращает текст ответа модели.
     * При HTTP 429/500/503 повторяет 2 раза с паузами, затем пробует облегчённую модель.
     */
    fun generate(
        apiKey: String,
        modelName: String,
        parts: List<JSONObject>,
        jsonResponse: Boolean = true,
        readTimeoutMs: Int = 90_000
    ): Result<String> {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ключ Gemini API не задан. Открой вкладку «Настройки» и вставь ключ."))
        }
        val primary = modelName.trim().ifEmpty { DEFAULT_MODEL }
        val plan = buildList {
            add(primary to 0L)
            add(primary to 2_000L)
            add(primary to 6_000L)
            if (primary != FALLBACK_MODEL) add(FALLBACK_MODEL to 1_000L)
        }
        var last: Result<String> = Result.failure(IllegalStateException("Нет ответа от Gemini"))
        for ((model, pauseMs) in plan) {
            if (pauseMs > 0) Thread.sleep(pauseMs)
            val res = generateOnce(key, model, parts, jsonResponse, readTimeoutMs)
            val err = res.exceptionOrNull() ?: return res
            if (model == FALLBACK_MODEL && model != primary) return last
            last = res
            val retryable = err is GeminiHttpException && err.code in setOf(429, 500, 503)
            if (!retryable) return last
        }
        return last
    }

    private fun generateOnce(
        apiKey: String,
        model: String,
        parts: List<JSONObject>,
        jsonResponse: Boolean,
        readTimeoutMs: Int
    ): Result<String> {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        return runCatching<String> {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            val partsArray = JSONArray().apply { parts.forEach { put(it) } }
            val config = JSONObject()
                .put("responseMimeType", if (jsonResponse) "application/json" else "text/plain")
                .put("temperature", 0.2)
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", partsArray)))
                .put("generationConfig", config)
                .toString()
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.let { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
                }.orEmpty()
                if (code !in 200..299) throw GeminiHttpException(code, describeHttpError(code, raw))
                if (jsonResponse) stripCodeFences(extractText(raw)) else extractText(raw).trim()
            } finally {
                conn.disconnect()
            }
        }.recoverCatching { err ->
            when (err) {
                is SocketTimeoutException ->
                    throw IllegalStateException("Gemini слишком долго отвечает. Проверь интернет и попробуй ещё раз.")
                is UnknownHostException ->
                    throw IllegalStateException("Нет интернета. Оценка по фото работает только онлайн, но можно ввести вручную.")
                else -> throw err
            }
        }
    }

    fun describeHttpError(code: Int, rawBody: String): String = when (code) {
        500, 503 -> "Серверы Google Gemini сейчас перегружены (HTTP $code). Попробуй ещё раз через минуту."
        429 -> "Превышен бесплатный лимит запросов Gemini (HTTP 429). Подожди минуту и повтори."
        400 -> "Gemini не принял запрос (HTTP 400): ${rawBody.take(200)}"
        401, 403 -> "Ошибка доступа Gemini API (HTTP $code). Проверь ключ в Настройках."
        404 -> "Модель Gemini не найдена (HTTP 404). Проверь название модели в Настройках (по умолчанию $DEFAULT_MODEL)."
        else -> "Ошибка сети или Gemini API (HTTP $code): ${rawBody.take(200)}"
    }

    private fun extractText(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought", false)) continue
            sb.append(p.optString("text", ""))
        }
        return sb.toString()
    }

    private fun stripCodeFences(text: String): String {
        val t = text.trim()
        return if (t.startsWith("```")) {
            t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        } else t
    }
}
