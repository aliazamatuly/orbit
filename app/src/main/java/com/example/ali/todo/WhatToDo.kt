package com.example.ali.todo

import android.content.Context
import com.example.jarvis.study.StudyBridge
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

/** Хранение для «Что поделать?»: список дел, очередь, сколько сделано по дням. */
object WhatToDo {
    private const val PREFS = "orbit_todo"

    /** Просьба открыть карточку (из чата, быстрой строки). */
    val open = MutableStateFlow(false)
    /** Растёт после изменений: экраны перечитывают. */
    val changed = MutableStateFlow(0)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun tasks(c: Context): List<TodoTask> = TaskPicker.decode(p(c).getString("tasks", null))

    fun setTasks(c: Context, list: List<TodoTask>) {
        p(c).edit().putString("tasks", TaskPicker.encode(list)).apply()
        changed.value++
    }

    fun resetTasks(c: Context) {
        p(c).edit().remove("tasks").apply()
        changed.value++
    }

    private fun today() = LocalDate.now().toEpochDay()

    fun doneToday(c: Context): Int = p(c).getInt("done_${today()}", 0)

    /** Очередь на сейчас. Сделанное сегодня по своему списку уходит в конец благодаря вращению. */
    fun queue(c: Context, sessionDone: Set<String>): List<Suggestion> {
        val deadlines = runCatching { StudyBridge.upcomingDeadlines(c) }.getOrDefault(emptyList())
            .map { PickDeadline(it.title, it.courseName, it.dueAtMs) }
        return TaskPicker.queue(
            deadlines, tasks(c), System.currentTimeMillis(),
            rotation = p(c).getInt("rotation", 0),
            doneKeys = sessionDone,
            lastKind = p(c).getString("lastKind", null)
        )
    }

    /** Отметить «Сделал». Возвращает, сколько сделано сегодня. */
    fun markDone(c: Context, s: Suggestion): Int {
        val pr = p(c)
        val n = doneToday(c) + 1
        val days = (pr.getStringSet("days", emptySet()) ?: emptySet()).toMutableSet()
        days += today().toString()
        val e = pr.edit().putInt("done_${today()}", n).putStringSet("days", days.filter {
            (it.toLongOrNull() ?: 0) > today() - 60
        }.toSet()).putString("lastKind", s.kind)
        // Своё дело сделано: в следующий раз начинаем со следующего по списку
        if (s.kind != "deadline") {
            val idx = tasks(c).indexOfFirst { "t:${it.title}" == s.key }
            if (idx >= 0) e.putInt("rotation", idx + 1)
        }
        // Старые счётчики по дням не копим
        pr.all.keys.filter { it.startsWith("done_") && (it.removePrefix("done_").toLongOrNull() ?: 0) < today() - 60 }
            .forEach { e.remove(it) }
        e.apply()
        changed.value++
        return n
    }

    /** Дней подряд хотя бы с одним делом. */
    fun streak(c: Context): Int {
        val days = (p(c).getStringSet("days", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()
        return TaskPicker.streak(days, today())
    }
}
