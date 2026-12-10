package com.example.jarvis.summary

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.jarvis.ai.GeminiVoice
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.QuietMode
import com.example.jarvis.core.SecretStore
import java.util.Locale

/**
 * Голос Jarvis. Системный синтезатор (выбранный движок и голос) или голос Gemini.
 * Играет через медиапоток, поэтому слушается громкости медиа. В тихом режиме молчит.
 * respectQuiet = false только для будильника.
 */
class Speaker(context: Context, private val respectQuiet: Boolean = true) : TextToSpeech.OnInitListener {
    private val app = context.applicationContext
    private val settings = AppSettings(app)
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var pending: Pair<String, (() -> Unit)?>? = null
    private var onDone: (() -> Unit)? = null
    private var tts: TextToSpeech = create()
    @Volatile private var track: AudioTrack? = null
    @Volatile private var generation = 0

    /** Вызывается, когда голос начал или закончил говорить (на главном потоке). */
    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    private val mediaAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun create(): TextToSpeech {
        val engine = settings.ttsEngine
        return if (engine.isBlank()) TextToSpeech(app, this) else TextToSpeech(app, this, engine)
    }

    /** Сменить движок (Google, Samsung…). */
    fun switchEngine(pkg: String) {
        settings.ttsEngine = pkg
        settings.voiceName = ""
        ready = false
        runCatching { tts.shutdown() }
        tts = create()
    }

    fun engines(): List<Pair<String, String>> = runCatching { tts.engines.map { it.name to it.label } }.getOrDefault(emptyList())

    fun currentEngine(): String = runCatching { tts.defaultEngine }.getOrDefault("")

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        tts.setLanguage(Locale.forLanguageTag("ru-RU"))
        tts.setAudioAttributes(mediaAttrs)
        applySettings()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post { onSpeakingChanged?.invoke(true) }
            }

            override fun onDone(utteranceId: String?) {
                main.post { finished() }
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
        pending?.let { (t, cb) -> speak(t, done = cb) }
        pending = null
    }

    private fun finished() {
        onSpeakingChanged?.invoke(false)
        val cb = onDone
        onDone = null
        cb?.invoke()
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

    /** Русские голоса выбранного движка: сначала качественные и сетевые. */
    fun russianVoices(): List<Voice> = try {
        tts.voices.orEmpty().filter { it.locale.language == "ru" }
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.isNetworkConnectionRequired.not() }.thenBy { it.name })
    } catch (_: Exception) {
        emptyList()
    }

    fun previewVoice(name: String, text: String) {
        try {
            tts.voices?.firstOrNull { it.name == name }?.let { tts.setVoice(it) }
        } catch (_: Exception) {
        }
        speak(text, force = true)
    }

    /** force = говорить даже в тихом режиме (кнопка «Прослушать»). */
    fun speak(text: String, force: Boolean = false, done: (() -> Unit)? = null) {
        if (respectQuiet && !force && QuietMode.isQuiet(app)) return
        if (settings.voiceMode == "gemini") {
            val key = runCatching { SecretStore(app).getGeminiKey() }.getOrDefault("")
            if (key.isNotBlank()) {
                speakGemini(key, text, done)
                return
            }
        }
        speakSystem(text, done)
    }

    private fun speakSystem(text: String, done: (() -> Unit)?) {
        if (!ready) {
            pending = text to done
            return
        }
        onDone = done
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.nanoTime()}")
    }

    private fun speakGemini(key: String, text: String, done: (() -> Unit)?) {
        stopAudio()
        val gen = ++generation
        onDone = done
        main.post { onSpeakingChanged?.invoke(true) }
        Thread {
            val pcm = GeminiVoice.synthesize(key, settings.geminiTtsModel, settings.geminiVoice, text).getOrNull()
            if (gen != generation) return@Thread
            if (pcm == null || pcm.isEmpty()) {
                main.post { if (gen == generation) speakSystem(text, done) }
                return@Thread
            }
            play(pcm, gen)
        }.start()
    }

    private fun play(pcm: ByteArray, gen: Int) {
        val t = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(mediaAttrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(GeminiVoice.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size)
                .build()
        }.getOrNull() ?: run { main.post { finished() }; return }
        track = t
        t.write(pcm, 0, pcm.size)
        t.play()
        val ms = pcm.size / 2 * 1000L / GeminiVoice.SAMPLE_RATE
        main.postDelayed({
            if (gen == generation) {
                stopAudio()
                finished()
            }
        }, ms + 150)
    }

    private fun stopAudio() {
        track?.let { runCatching { it.stop(); it.release() } }
        track = null
    }

    fun stop() {
        generation++
        onDone = null
        pending = null
        stopAudio()
        runCatching { tts.stop() }
        onSpeakingChanged?.invoke(false)
    }

    fun shutdown() {
        stop()
        runCatching { tts.shutdown() }
    }
}
