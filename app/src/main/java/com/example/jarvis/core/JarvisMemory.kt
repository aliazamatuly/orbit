package com.example.jarvis.core

import android.content.Context
import org.json.JSONArray

/** Что Jarvis запомнил по просьбе «Запомни …». Хранится только на телефоне. */
class JarvisMemory(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("jarvis_memory", Context.MODE_PRIVATE)

    fun all(): List<String> {
        val arr = runCatching { JSONArray(p.getString("facts", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    fun add(fact: String) {
        val f = fact.trim()
        if (f.isEmpty()) return
        save((all().filterNot { it.equals(f, ignoreCase = true) } + f).takeLast(50))
    }

    fun remove(fact: String) = save(all().filterNot { it == fact })

    private fun save(list: List<String>) {
        p.edit().putString("facts", JSONArray(list).toString()).apply()
    }
}
