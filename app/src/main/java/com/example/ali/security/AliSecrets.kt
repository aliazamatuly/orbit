package com.example.ali.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Один ключ Gemini на всё приложение: Учёба, Еда, Бюджет и Jarvis берут его отсюда.
 * Хранится только на телефоне в EncryptedSharedPreferences (ключ шифрования в Android Keystore).
 * Резервное копирование выключено (allowBackup=false), ключ никогда не пишется в логи.
 */
object AliSecrets {
    private const val FILE = "ali_encrypted_secrets"
    private const val KEY_GEMINI = "gemini_api_key"

    @Volatile
    private var prefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences =
        prefs ?: synchronized(this) {
            prefs ?: run {
                val app = context.applicationContext
                val masterKey = MasterKey.Builder(app)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    app,
                    FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                ).also { prefs = it }
            }
        }

    fun geminiKey(context: Context): String =
        runCatching { prefs(context).getString(KEY_GEMINI, "").orEmpty() }.getOrDefault("")

    fun setGeminiKey(context: Context, value: String) {
        val v = value.trim()
        val p = prefs(context)
        if (v.isEmpty()) p.edit().remove(KEY_GEMINI).apply() else p.edit().putString(KEY_GEMINI, v).apply()
    }

    fun hasGeminiKey(context: Context): Boolean = geminiKey(context).isNotBlank()
}
