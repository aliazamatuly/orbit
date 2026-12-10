package com.example.study.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Общий клиент Gemini API (generateContent) с повторами при перегрузке серверов.
 * Вызывать только из фонового потока (Dispatchers.IO).
 */
object GeminiClient {

    const val DEFAULT_MODEL = "gemini-flash-latest"
    private const val FALLBACK_MODEL = "gemini-flash-lite-latest"

    class GeminiHttpException(val code: Int, message: String) : IllegalStateException(message)

    /** Текстовая часть запроса. */
    fun textPart(text: String): JSONObject = JSONObject().put("text", text)

    /** Файл (картинка или PDF) в base64. */
    fun inlinePart(mimeType: String, base64Data: String): JSONObject =
        JSONObject().put(
            "inline_data",
            JSONObject().put("mime_type", mimeType).put("data", base64Data)
        )

    /**
     * Отправляет части запроса и возвращает текст ответа модели.
     * При HTTP 429/500/503 повторяет запрос до 3 раз с паузами, затем пробует облегчённую модель.
     */
    fun generate(
        apiKey: String,
        modelName: String,
        parts: List<JSONObject>,
        jsonResponse: Boolean = true,
        readTimeoutMs: Int = 180_000
    ): Result<String> {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ключ Gemini API не задан в Настройках"))
        }
        val primary = modelName.trim().ifEmpty { DEFAULT_MODEL }
        val plan = buildList {
            add(primary to 0L)
            add(primary to 5_000L)
            add(primary to 15_000L)
            if (primary != FALLBACK_MODEL) add(FALLBACK_MODEL to 3_000L)
        }
        var last: Result<String> = Result.failure(IllegalStateException("Нет ответа от Gemini"))
        for ((model, pauseMs) in plan) {
            if (pauseMs > 0) Thread.sleep(pauseMs)
            val res = generateOnce(key, model, parts, jsonResponse, readTimeoutMs)
            val err = res.exceptionOrNull() ?: return res
            // Если запасная модель недоступна, показываем исходную ошибку перегрузки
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
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        return runCatching<String> {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 30_000
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            val partsArray = JSONArray().apply { parts.forEach { put(it) } }
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", partsArray)))
                .put(
                    "generationConfig",
                    JSONObject().put("responseMimeType", if (jsonResponse) "application/json" else "text/plain")
                )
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
            if (err is SocketTimeoutException) {
                throw IllegalStateException("Gemini слишком долго отвечает. Проверьте интернет и попробуйте ещё раз.")
            }
            throw err
        }
    }

    /** Ссылка на файл, загруженный через Files API. */
    fun filePart(mimeType: String, fileUri: String): JSONObject =
        JSONObject().put("file_data", JSONObject().put("mime_type", mimeType).put("file_uri", fileUri))

    /**
     * Загружает большой файл (например, аудио лекции) в Gemini Files API и ждёт, пока он будет готов.
     * Возвращает file uri для filePart(). Файл хранится у Google 48 часов, потом удаляется сам.
     */
    fun uploadFile(apiKey: String, file: java.io.File, mimeType: String, displayName: String): Result<String> = runCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty()) { "Ключ Gemini API не задан в Настройках" }
        val start = (URL("https://generativelanguage.googleapis.com/upload/v1beta/files?key=$key")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            setRequestProperty("X-Goog-Upload-Command", "start")
            setRequestProperty("X-Goog-Upload-Header-Content-Length", file.length().toString())
            setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType)
            setRequestProperty("Content-Type", "application/json")
        }
        val uploadUrl = try {
            OutputStreamWriter(start.outputStream, Charsets.UTF_8).use {
                it.write(JSONObject().put("file", JSONObject().put("display_name", displayName)).toString())
            }
            val code = start.responseCode
            if (code !in 200..299) {
                val body = start.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw GeminiHttpException(code, describeHttpError(code, body))
            }
            start.getHeaderField("X-Goog-Upload-URL") ?: start.getHeaderField("x-goog-upload-url")
                ?: throw IllegalStateException("Gemini не выдал адрес для загрузки файла")
        } finally {
            start.disconnect()
        }

        val up = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 300_000
            doOutput = true
            setFixedLengthStreamingMode(file.length())
            setRequestProperty("X-Goog-Upload-Offset", "0")
            setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
        }
        val fileJson = try {
            file.inputStream().use { input -> up.outputStream.use { out -> input.copyTo(out) } }
            val code = up.responseCode
            val body = (if (code in 200..299) up.inputStream else up.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw GeminiHttpException(code, describeHttpError(code, body))
            JSONObject(body).getJSONObject("file")
        } finally {
            up.disconnect()
        }

        val name = fileJson.getString("name")
        val uri = fileJson.getString("uri")
        var state = fileJson.optString("state", "PROCESSING")
        var waited = 0
        while (state == "PROCESSING" && waited < 300) {
            Thread.sleep(5_000)
            waited += 5
            val check = (URL("https://generativelanguage.googleapis.com/v1beta/$name?key=$key")
                .openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 30_000
            }
            state = try {
                JSONObject(check.inputStream.bufferedReader().use { it.readText() }).optString("state", "PROCESSING")
            } finally {
                check.disconnect()
            }
        }
        if (state != "ACTIVE") throw IllegalStateException("Gemini не смог обработать аудиофайл (состояние: $state)")
        uri
    }

    fun describeHttpError(code: Int, rawBody: String): String = when (code) {
        500, 503 -> "Серверы Google Gemini сейчас перегружены (HTTP $code). Это не ошибка приложения: попробуйте ещё раз через несколько минут."
        429 -> "Превышен бесплатный лимит запросов Gemini API (HTTP 429). Подождите минуту и повторите."
        400 -> "Gemini не принял запрос (HTTP 400). Возможно, файл слишком большой или повреждён: ${rawBody.take(200)}"
        401, 403 -> "Ошибка доступа Gemini API (HTTP $code). Проверьте ключ API в Настройках."
        404 -> "Модель Gemini не найдена (HTTP 404). Проверьте название модели в Настройках (по умолчанию $DEFAULT_MODEL)."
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
