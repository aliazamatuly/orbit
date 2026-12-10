package com.example.jarvis.core

import android.content.Context
import com.example.ali.security.AliSecrets

/** Общий для всего приложения ключ Gemini (см. AliSecrets). Ключ никогда не пишется в логи. */
class SecretStore(context: Context) {
    private val appContext = context.applicationContext

    fun getGeminiKey(): String = AliSecrets.geminiKey(appContext)

    fun setGeminiKey(value: String) = AliSecrets.setGeminiKey(appContext, value)

    fun hasGeminiKey(): Boolean = AliSecrets.hasGeminiKey(appContext)
}
