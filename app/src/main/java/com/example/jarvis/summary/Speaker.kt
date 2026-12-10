package com.example.jarvis.summary

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.jarvis.core.AppSettings
import java.util.Locale

/** Голос Jarvis: системный синтезатор речи. Голос, скорость и тон берутся из настроек. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private val settings = AppSettings(context)
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var pending: Pair<String, (() -> Unit)?>? = null
    private var onDone: (() -> Unit)? = null
    private val tts = TextToSpeech(context.applicationContext, this)

    /** Вызывается, когда голос начал или закончил говорить (на главном потоке). */
    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        tts.setLanguage(Locale.forLanguageTag("ru-RU"))
        applySettings()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post { onSpeakingChanged?.invoke(true) }
            }

            override fun onDone(utteranceId: String?) {
                main.post {
                    onSpeakingChanged?.invoke(false)
                    val cb = onDone
                    onDone = null
                    cb?.invoke()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post {
                    onSpeakingChanged?.invoke(false)
                    onDone = null
                }
            }
        })
        ready = true
        pending?.let { (t, cb) -> speak(t, cb) }
        pending = null
    }

    fun applySettings() {
        try {
            val name = settings.voiceName
            if (name.isNotBlank()) tts.voices?.firstOrNull { it.name == name }?.let { tts.setVoice(it) }
            tts.setSpeechRate(settings.speechRate)
            tts.setPitch(settings.speechPitch)
        } catch (_: Exception) {
        }
    }

    /** Русские голоса, установленные на телефоне. */
    fun russianVoices(): List<Voice> = try {
        tts.voices.orEmpty().filter { it.locale.language == "ru" }.sortedBy { it.name }
    } catch (_: Exception) {
        emptyList()
    }

    fun previewVoice(name: String, text: String) {
        try {
            tts.voices?.firstOrNull { it.name == name }?.let { tts.setVoice(it) }
        } catch (_: Exception) {
        }
        speak(text)
    }

    fun speak(text: String, done: (() -> Unit)? = null) {
        if (!ready) {
            pending = text to done
            return
        }
        onDone = done
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.nanoTime()}")
    }

    fun stop() {
        onDone = null
        tts.stop()
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        onDone = null
        tts.stop()
        tts.shutdown()
    }
}
