package com.example.jarvis.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** Клиент Gemini API (бесплатный уровень). Вызывать только из фонового потока. */
object Gemini {
    const val DEFAULT_MODEL = "gemini-flash-latest"
    private const val FALLBACK_MODEL = "gemini-flash-lite-latest"

    data class Turn(val fromUser: Boolean, val text: String)

    class HttpError(val code: Int, message: String) : IllegalStateException(message)

    /**
     * Диалог: системная инструкция + история. При перегрузке (429/500/503) повторяет
     * и в конце пробует облегчённую модель.
     */
    fun chat(apiKey: String, model: String, system: String, turns: List<Turn>, json: Boolean): Result<String> {
        val key = apiKey.trim()
        if (key.isEmpty()) return Result.failure(IllegalArgumentException("Нет ключа Gemini. Вставь его в настройках (шестерёнка на вкладке «Сегодня»)."))
        val primary = model.trim().ifEmpty { DEFAULT_MODEL }
        val plan = buildList {
            add(primary to 0L)
            add(primary to 3_000L)
            if (primary != FALLBACK_MODEL) add(FALLBACK_MODEL to 1_000L)
        }
        var last: Result<String> = Result.failure(IllegalStateException("Нет ответа от Gemini"))
        for ((m, pause) in plan) {
            if (pause > 0) Thread.sleep(pause)
            val r = once(key, m, system, turns, json)
            val e = r.exceptionOrNull() ?: return r
            if (m == FALLBACK_MODEL && m != primary) return last
            last = r
            if (!(e is HttpError && e.code in setOf(429, 500, 503))) return last
        }
        return last
    }

    private fun once(key: String, model: String, system: String, turns: List<Turn>, json: Boolean): Result<String> =
        runCatching<String> {
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                // Ключ в заголовке, а не в адресе: так он не попадает в логи прокси и системы
                setRequestProperty("x-goog-api-key", key)
            }
            val contents = JSONArray()
            turns.forEach { t ->
                contents.put(
                    JSONObject()
                        .put("role", if (t.fromUser) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", t.text)))
                )
            }
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("responseMimeType", if (json) "application/json" else "text/plain")
                        .put("temperature", 0.7)
                )
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
                val code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.let { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
                }.orEmpty()
                if (code !in 200..299) throw HttpError(code, describe(code, raw))
                extractText(raw).trim()
            } finally {
                conn.disconnect()
            }
        }.recoverCatching { e ->
            if (e is SocketTimeoutException) throw IllegalStateException("Gemini долго не отвечает. Проверь интернет.")
            if (e is java.net.UnknownHostException) throw IllegalStateException("Нет интернета.")
            throw e
        }

    /** Ответ с поиском Google: текст и найденные источники (название сайта, ссылка). */
    data class Grounded(val text: String, val sources: List<Pair<String, String>>)

    /** Запрос с инструментом google_search. При перегрузке повторяет и пробует облегчённую модель. */
    fun grounded(apiKey: String, model: String, prompt: String): Result<Grounded> {
        val key = apiKey.trim()
        if (key.isEmpty()) return Result.failure(IllegalArgumentException("Нет ключа Gemini. Вставь его в настройках (шестерёнка на вкладке «Сегодня»)."))
        val primary = model.trim().ifEmpty { DEFAULT_MODEL }
        val plan = buildList {
            add(primary to 0L)
            add(primary to 4_000L)
            if (primary != FALLBACK_MODEL) add(FALLBACK_MODEL to 1_000L)
        }
        var last: Result<Grounded> = Result.failure(IllegalStateException("Нет ответа от Gemini"))
        for ((m, pause) in plan) {
            if (pause > 0) Thread.sleep(pause)
            val r = groundedOnce(key, m, prompt)
            val e = r.exceptionOrNull() ?: return r
            last = r
            if (!(e is HttpError && e.code in setOf(429, 500, 503))) return last
        }
        return last
    }

    private fun groundedOnce(key: String, model: String, prompt: String): Result<Grounded> = runCatching<Grounded> {
        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", key)
        }
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            .put("generationConfig", JSONObject().put("temperature", 0.4))
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.let { s ->
                BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (code !in 200..299) throw HttpError(code, describe(code, raw))
            val sources = ArrayList<Pair<String, String>>()
            val chunks = JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
            if (chunks != null) for (i in 0 until chunks.length()) {
                val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                val uri = web.optString("uri", "")
                if (uri.startsWith("http")) sources += web.optString("title", "") to uri
            }
            Grounded(extractText(raw).trim(), sources)
        } finally {
            conn.disconnect()
        }
    }.recoverCatching { e ->
        if (e is SocketTimeoutException) throw IllegalStateException("Gemini долго не отвечает. Проверь интернет.")
        if (e is java.net.UnknownHostException) throw IllegalStateException("Нет интернета.")
        throw e
    }

    fun describe(code: Int, raw: String): String = when (code) {
        500, 503 -> "Серверы Gemini перегружены. Попробуй через минуту."
        429 -> "Закончился бесплатный лимит Gemini на эту минуту. Подожди немного."
        400 -> "Gemini не принял запрос: ${raw.take(160)}"
        401, 403 -> "Gemini не принял ключ. Проверь ключ в настройках (шестерёнка на вкладке «Сегодня»)."
        404 -> "Модель Gemini не найдена. Проверь название модели в настройках (шестерёнка на вкладке «Сегодня»)."
        else -> "Ошибка Gemini (HTTP $code)."
    }

    private fun extractText(raw: String): String {
        val parts = JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought", false)) continue
            sb.append(p.optString("text", ""))
        }
        return sb.toString()
    }
}
