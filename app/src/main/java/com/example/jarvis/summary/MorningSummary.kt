package com.example.jarvis.summary

import android.content.Context
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.Days
import com.example.jarvis.core.DueText
import com.example.jarvis.core.TimeText
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.data.ReminderType
import com.example.jarvis.data.kind
import com.example.jarvis.study.StudyBridge
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MorningSummary(
    val greeting: String,
    val dateText: String,
    val classes: List<String>,
    val deadlines: List<String>,
    val today: List<String>,
    val focusLine: String,
    val focusSuggestion: String?,
    val studyStatus: StudyBridge.Status,
    val nextAlarm: String?,
    /** Еда и бюджет из соседних вкладок ALI. */
    val foodLine: String? = null,
    val budgetLine: String? = null,
    val budgetSpeech: String? = null
) {
    /** Текст для чтения вслух. Коротко, без длинных списков. */
    fun speech(): String = buildString {
        append("$greeting. Сегодня $dateText. ")
        if (classes.isEmpty()) append("Пар сегодня нет. ")
        else append("Пар: ${classes.size}. Первая: ${classes.first()}. ")
        if (deadlines.isNotEmpty()) append("Ближайший дедлайн: ${deadlines.first()}. ")
        if (today.isNotEmpty()) append("Ещё сегодня: ${today.joinToString(", ")}. ")
        if (budgetSpeech != null) append("$budgetSpeech ")
        append(focusLine)
    }
}

object SummaryBuilder {
    private val ru: Locale = Locale.forLanguageTag("ru-RU")

    suspend fun build(context: Context): MorningSummary {
        val dao = JarvisDatabase.get(context).dao()
        val settings = AppSettings(context)
        val now = LocalTime.now()
        val today = LocalDate.now()
        val name = settings.userName
        val hello = when (now.hour) {
            in 0..4 -> "Доброй ночи"
            in 5..11 -> "Доброе утро"
            in 12..17 -> "Добрый день"
            else -> "Добрый вечер"
        } + if (name.isNotBlank()) ", $name" else ""

        val status = StudyBridge.status(context)
        val classes = if (status == StudyBridge.Status.OK) {
            StudyBridge.todayClasses(context).map { c ->
                buildString {
                    append("${TimeText.hm(c.startMinutes)}–${TimeText.hm(c.endMinutes)} ")
                    append(c.courseCode.ifBlank { c.title })
                    if (c.location.isNotBlank()) append(" · ${c.location}")
                }
            }
        } else emptyList()

        val weekAhead = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000
        val rawDeadlines = if (status == StudyBridge.Status.OK) StudyBridge.upcomingDeadlines(context) else emptyList()
        val deadlines = rawDeadlines
            .filter { it.dueAtMs <= weekAhead }
            .take(3)
            .map { "${it.courseName.ifBlank { "Курс" }} · ${it.title} — ${DueText.relative(it.dueAtMs)}" }

        val reminders = dao.getReminders().filter { it.enabled && Days.contains(it.daysMask, today.dayOfWeek) }
        val todayItems = reminders
            .filter { it.kind in setOf(ReminderType.VITAMINS, ReminderType.GYM, ReminderType.CHORE) }
            .sortedBy { it.startMinutes }
            .map { "${it.title.lowercase(ru)} в ${TimeText.hm(it.startMinutes)}" }
            .toMutableList()
        if (reminders.any { it.kind == ReminderType.GYM }) {
            val last = dao.lastWorkoutDay()
            if (last != null) {
                val ago = today.toEpochDay() - last
                todayItems += if (ago <= 0) "тренировка уже записана" else "последняя тренировка $ago дн. назад"
            }
        }

        val focus = dao.getFocus(today.toEpochDay())
        val suggestion = rawDeadlines.firstOrNull { it.dueAtMs >= System.currentTimeMillis() }
            ?.let { "${it.courseName} · ${it.title}" }
        val focusLine = when {
            focus == null -> "Выбери одно главное дело на сегодня." + (suggestion?.let { " Например: $it." } ?: "")
            focus.done -> "Главное дело сделано. Остальное бонус."
            else -> "Главное на сегодня: ${focus.title}."
        }

        val hub = runCatching { com.example.ali.hub.Hub.snapshot(context) }.getOrNull()
        val budgetSpeech = hub?.budget?.let { b ->
            if (b.weekLeft >= 0) "На неделю осталось ${Math.round(b.weekLeft)} тенге, примерно ${Math.round(b.perDayWeek)} в день."
            else "Бюджет недели превышен на ${Math.round(-b.weekLeft)} тенге."
        }

        return MorningSummary(
            greeting = hello,
            dateText = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ru)),
            classes = classes,
            deadlines = deadlines,
            today = todayItems,
            focusLine = focusLine,
            focusSuggestion = suggestion,
            studyStatus = status,
            nextAlarm = AlarmController.nextAlarmText(context),
            foodLine = hub?.foodLine(),
            budgetLine = hub?.budgetLine(),
            budgetSpeech = budgetSpeech
        )
    }
}
