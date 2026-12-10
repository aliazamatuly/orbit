package com.example.jarvis.ai

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Голос Gemini (синтез речи через Interactions API). Возвращает PCM 16 бит, моно, 24 кГц.
 * Вызывать из фонового потока. При любой ошибке Speaker говорит системным голосом.
 */
object GeminiVoice {
    const val SAMPLE_RATE = 24_000

    val VOICES = listOf("Charon", "Orus", "Fenrir", "Iapetus", "Algieba", "Kore", "Puck", "Aoede", "Leda", "Zephyr")

    fun synthesize(apiKey: String, model: String, voice: String, text: String): Result<ByteArray> = runCatching {
        val body = JSONObject()
            .put("model", model)
            .put("input", JSONArray().put(JSONObject()
                .put("type", "user_input")
                .put("content", JSONArray().put(JSONObject()
                    .put("type", "text")
                    .put("text", text)
                    .put("annotations", JSONArray().put(JSONObject()
                        .put("type", "speech_metadata")
                        .put("style", "спокойно, уверенно, слегка иронично, как дворецкий")))))))
            .put("response_format", JSONObject().put("type", "audio").put("mime_type", "audio/l16"))
            .put("generation_config", JSONObject().put("speech_config", JSONArray().put(JSONObject().put("voice", voice))))
        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/interactions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) error("Gemini TTS $code")
        val b64 = findAudio(JSONObject(raw)) ?: error("Нет аудио в ответе")
        var pcm = Base64.decode(b64, Base64.DEFAULT)
        // Если пришёл WAV, отрезаем заголовок
        if (pcm.size > 44 && String(pcm, 0, 4) == "RIFF") pcm = pcm.copyOfRange(44, pcm.size)
        pcm
    }

    /** Ищем base64-аудио: steps[].content[] (type=audio).data или inlineData.data. */
    private fun findAudio(o: Any?): String? = when (o) {
        is JSONObject -> {
            if ((o.optString("type") == "audio" || o.has("mimeType") || o.has("mime_type")) && o.optString("data").length > 100) o.optString("data")
            else o.keys().asSequence().firstNotNullOfOrNull { findAudio(o.opt(it)) }
        }
        is JSONArray -> (0 until o.length()).firstNotNullOfOrNull { findAudio(o.opt(it)) }
        else -> null
    }
}
