package com.example.jarvis.core

import android.content.Context
import android.content.SharedPreferences

/** Простые настройки приложения (не секреты). */
class AppSettings(context: Context) {
    private val p: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var userName: String
        get() = p.getString("userName", "").orEmpty()
        set(v) = p.edit().putString("userName", v.trim()).apply()

    // Будильник
    /** Сколько минут звонит один раунд, если на него не реагируют. */
    var ringMinutes: Int
        get() = p.getInt("ringMinutes", 3)
        set(v) = p.edit().putInt("ringMinutes", v.coerceIn(1, 10)).apply()

    /** Через сколько минут звонить снова, если раунд пропущен. */
    var retryMinutes: Int
        get() = p.getInt("retryMinutes", 5)
        set(v) = p.edit().putInt("retryMinutes", v.coerceIn(1, 30)).apply()

    /** Сколько проверок «ты не спишь?» после решения примеров. */
    var requiredChecks: Int
        get() = p.getInt("requiredChecks", 2)
        set(v) = p.edit().putInt("requiredChecks", v.coerceIn(0, 6)).apply()

    var checkIntervalMinutes: Int
        get() = p.getInt("checkIntervalMinutes", 5)
        set(v) = p.edit().putInt("checkIntervalMinutes", v.coerceIn(2, 30)).apply()

    /** Сколько секунд даётся на ответ в проверке. */
    var checkWindowSeconds: Int
        get() = p.getInt("checkWindowSeconds", 60)
        set(v) = p.edit().putInt("checkWindowSeconds", v.coerceIn(20, 300)).apply()

    var mathCount: Int
        get() = p.getInt("mathCount", 3)
        set(v) = p.edit().putInt("mathCount", v.coerceIn(1, 6)).apply()

    // Подстраховка: сообщение близкому
    var smsEnabled: Boolean
        get() = p.getBoolean("smsEnabled", false)
        set(v) = p.edit().putBoolean("smsEnabled", v).apply()

    var smsPhone: String
        get() = p.getString("smsPhone", "").orEmpty()
        set(v) = p.edit().putString("smsPhone", v.trim()).apply()

    var smsContactName: String
        get() = p.getString("smsContactName", "").orEmpty()
        set(v) = p.edit().putString("smsContactName", v.trim()).apply()

    var smsText: String
        get() = p.getString("smsText", DEFAULT_SMS).orEmpty()
        set(v) = p.edit().putString("smsText", v).apply()

    var smsAfterRounds: Int
        get() = p.getInt("smsAfterRounds", 3)
        set(v) = p.edit().putInt("smsAfterRounds", v.coerceIn(1, 10)).apply()

    var focusMinutes: Int
        get() = p.getInt("focusMinutes", 25)
        set(v) = p.edit().putInt("focusMinutes", v.coerceIn(5, 90)).apply()

    // Будильник: способ выключения
    /** "math" или "barcode" */
    var alarmMethod: String
        get() = p.getString("alarmMethod", "math") ?: "math"
        set(v) = p.edit().putString("alarmMethod", v).apply()

    /** Штрихкод предмета в ванной, который нужно отсканировать, чтобы выключить будильник. */
    var wakeBarcode: String
        get() = p.getString("wakeBarcode", "").orEmpty()
        set(v) = p.edit().putString("wakeBarcode", v).apply()

    /** Громкость нарастает постепенно (первые 40 секунд). */
    var volumeRamp: Boolean
        get() = p.getBoolean("volumeRamp", true)
        set(v) = p.edit().putBoolean("volumeRamp", v).apply()

    // Jarvis (голос и Gemini)
    var geminiModel: String
        get() = p.getString("geminiModel", "gemini-flash-latest") ?: "gemini-flash-latest"
        set(v) = p.edit().putString("geminiModel", v.trim()).apply()

    /** Можно ли отправлять в Gemini тексты заметок. */
    var shareNotes: Boolean
        get() = p.getBoolean("shareNotes", true)
        set(v) = p.edit().putBoolean("shareNotes", v).apply()

    /** После ответа Jarvis сразу снова слушает (режим разговора). */
    var conversationMode: Boolean
        get() = p.getBoolean("conversationMode", true)
        set(v) = p.edit().putBoolean("conversationMode", v).apply()

    /** Имя голоса синтезатора речи. Пусто = голос по умолчанию. */
    var voiceName: String
        get() = p.getString("voiceName", "").orEmpty()
        set(v) = p.edit().putString("voiceName", v).apply()

    var speechRate: Float
        get() = p.getFloat("speechRate", 1.05f)
        set(v) = p.edit().putFloat("speechRate", v.coerceIn(0.6f, 1.6f)).apply()

    var speechPitch: Float
        get() = p.getFloat("speechPitch", 0.9f)
        set(v) = p.edit().putFloat("speechPitch", v.coerceIn(0.5f, 1.5f)).apply()

    /** Как Jarvis обращается: «сэр» по умолчанию. */
    val address: String get() = userName.ifBlank { "сэр" }

    /** Синтезатор речи (пакет), пусто = системный по умолчанию. */
    var ttsEngine: String
        get() = p.getString("ttsEngine", "").orEmpty()
        set(v) = p.edit().putString("ttsEngine", v).apply()

    /** "system" или "gemini" (голос Gemini через интернет, при ошибке системный). */
    var voiceMode: String
        get() = p.getString("voiceMode", "system") ?: "system"
        set(v) = p.edit().putString("voiceMode", v).apply()

    var geminiVoice: String
        get() = p.getString("geminiVoice", "Charon") ?: "Charon"
        set(v) = p.edit().putString("geminiVoice", v).apply()

    var geminiTtsModel: String
        get() = p.getString("geminiTtsModel", "gemini-3.8-flash-tts") ?: "gemini-3.8-flash-tts"
        set(v) = p.edit().putString("geminiTtsModel", v.trim()).apply()

    /** Отвечать вслух, когда спрашиваю голосом. На напечатанное Jarvis всегда отвечает текстом. */
    var speakReplies: Boolean
        get() = p.getBoolean("speakReplies", true)
        set(v) = p.edit().putBoolean("speakReplies", v).apply()

    /** Тихий режим вручную: 0 = выключен, -1 = пока не выключу, иначе до этого времени (мс). */
    var quietUntil: Long
        get() = p.getLong("quietUntil", 0L)
        set(v) = p.edit().putLong("quietUntil", v).apply()

    var quietInClass: Boolean
        get() = p.getBoolean("quietInClass", true)
        set(v) = p.edit().putBoolean("quietInClass", v).apply()

    var quietWhenSilent: Boolean
        get() = p.getBoolean("quietWhenSilent", true)
        set(v) = p.edit().putBoolean("quietWhenSilent", v).apply()

    /** Будильник, если телефон на беззвучном: "ring" (звонить) или "vibrate". */
    var alarmWhenSilent: String
        get() = p.getString("alarmWhenSilent", "ring") ?: "ring"
        set(v) = p.edit().putString("alarmWhenSilent", v).apply()

    var seeded: Boolean
        get() = p.getBoolean("seeded", false)
        set(v) = p.edit().putBoolean("seeded", v).apply()

    companion object {
        const val DEFAULT_SMS = "Родной, я сейчас сплю, не могу ответить. Напишу, как проснусь."
    }
}
