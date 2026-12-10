package com.example.calories.security

import android.content.Context
import com.example.ali.security.AliSecrets

/** Общий для всего приложения ключ Gemini (см. AliSecrets). */
class EncryptedSecretStore(context: Context) {
    private val appContext = context.applicationContext

    fun getGeminiApiKey(): String = AliSecrets.geminiKey(appContext)

    /** Пустое поле не стирает общий ключ: его могли вставить в другой вкладке. */
    fun setGeminiApiKey(apiKey: String) {
        if (apiKey.isNotBlank()) AliSecrets.setGeminiKey(appContext, apiKey)
    }
}
