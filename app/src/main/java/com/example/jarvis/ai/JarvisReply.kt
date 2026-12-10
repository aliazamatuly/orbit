package com.example.jarvis.ai

import org.json.JSONObject
import java.time.LocalDate

/** Действие, которое Jarvis предлагает. Выполняется только после подтверждения. */
sealed class JarvisAction {
    abstract val label: String

    data class Note(val text: String, val diary: Boolean) : JarvisAction() {
        override val label get() = (if (diary) "Запись в дневник: " else "Заметка: ") + text
    }

    data class Workout(val text: String) : JarvisAction() {
        override val label get() = "Тренировка: $text"
    }

    data class Reminder(val title: String, val minutes: Int, val epochDay: Long?, val daily: Boolean) : JarvisAction() {
        override val label: String
            get() {
                val t = "%02d:%02d".format(minutes / 60, minutes % 60)
                val whenText = when {
                    daily -> "каждый день в $t"
                    epochDay == LocalDate.now().toEpochDay() -> "сегодня в $t"
                    epochDay == LocalDate.now().toEpochDay() + 1 -> "завтра в $t"
                    epochDay != null -> "${LocalDate.ofEpochDay(epochDay)} в $t"
                    else -> "в $t"
                }
                return "Напоминание «$title» $whenText"
            }
    }

    data class Focus(val title: String) : JarvisAction() {
        override val label get() = "Главное дело дня: $title"
    }

    data class Expense(val amount: Double, val currency: String, val category: String, val note: String) : JarvisAction() {
        override val label: String
            get() {
                val a = if (amount % 1.0 == 0.0) amount.toLong().toString() else "%.2f".format(java.util.Locale.US, amount).trimEnd('0').trimEnd('.')
                val cur = if (currency == "KZT") "₸" else "RM"
                val cat = com.example.ali.budget.Category.of(category)
                return "Трата: $a $cur · ${note.ifBlank { cat.label }}"
            }
    }

    data class Income(val amount: Double, val currency: String, val note: String) : JarvisAction() {
        override val label: String
            get() {
                val a = if (amount % 1.0 == 0.0) amount.toLong().toString() else "%.2f".format(java.util.Locale.US, amount).trimEnd('0').trimEnd('.')
                return "Пополнение: +$a ${if (currency == "KZT") "₸" else "RM"}" + if (note.isNotBlank()) " · $note" else ""
            }
    }

    data class Memory(val text: String) : JarvisAction() {
        override val label get() = "Запомнить: $text"
    }

    data class Food(val name: String, val kcal: Int, val protein: Double, val fat: Double, val carbs: Double) : JarvisAction() {
        override val label get() = "Еда: $name · $kcal ккал, Б ${protein.toInt()} / Ж ${fat.toInt()} / У ${carbs.toInt()}"
    }

    data class Timer(val minutes: Int) : JarvisAction() {
        override val label get() = "Учебный таймер на $minutes мин"
    }
}

data class JarvisReply(val say: String, val action: JarvisAction?)

/** Разбор ответа модели. Чистая логика, проверяется тестами. */
object ReplyParser {
    private val timeRe = Regex("""^(\d{1,2})[:.](\d{2})$""")

    fun parse(raw: String, today: LocalDate, now: java.time.LocalTime = java.time.LocalTime.now()): JarvisReply {
        val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = try {
            JSONObject(text)
        } catch (_: Exception) {
            return JarvisReply(text.ifBlank { "Простите, я не расслышал ответ сервера." }, null)
        }
        val say = obj.optString("say", "").trim()
        val a = obj.optJSONObject("action")
        val action = a?.let { parseAction(it, today, now) }
        return JarvisReply(say.ifBlank { action?.label ?: "Готов." }, action)
    }

    private fun parseAction(a: JSONObject, today: LocalDate, now: java.time.LocalTime): JarvisAction? =
        when (a.optString("type")) {
            "note" -> a.optString("text").takeIf { it.isNotBlank() }?.let { JarvisAction.Note(it.trim(), a.optBoolean("diary", false)) }
            "workout" -> a.optString("text").takeIf { it.isNotBlank() }?.let { JarvisAction.Workout(it.trim()) }
            "focus" -> a.optString("title").takeIf { it.isNotBlank() }?.let { JarvisAction.Focus(it.trim()) }
            "timer" -> JarvisAction.Timer(a.optInt("minutes", 25).coerceIn(5, 120))
            "expense" -> {
                val amount = a.optDouble("amount", Double.NaN)
                if (amount.isNaN() || amount <= 0 || amount > 10_000_000) null else {
                    val cur = a.optString("currency").uppercase().let { if (it == "KZT" || it == "₸" || it == "ТЕНГЕ") "KZT" else "MYR" }
                    val note = a.optString("note").trim()
                    val cat = a.optString("category").trim().ifBlank { com.example.ali.budget.Category.guess(note).key }
                    JarvisAction.Expense(amount, cur, com.example.ali.budget.Category.of(cat).key, note)
                }
            }
            "income" -> {
                val amount = a.optDouble("amount", Double.NaN)
                if (amount.isNaN() || amount <= 0 || amount > 50_000_000) null else {
                    val cur = a.optString("currency").uppercase().let { if (it == "KZT" || it == "₸" || it == "ТЕНГЕ") "KZT" else "MYR" }
                    JarvisAction.Income(amount, cur, a.optString("note").trim())
                }
            }
            "memory" -> a.optString("text").trim().takeIf { it.isNotEmpty() }?.let { JarvisAction.Memory(it.take(300)) }
            "food" -> {
                val name = a.optString("name").trim()
                val kcal = a.optInt("kcal", -1)
                if (name.isEmpty() || kcal !in 1..5000) null else JarvisAction.Food(
                    name.take(80), kcal,
                    a.optDouble("protein", 0.0).coerceIn(0.0, 400.0),
                    a.optDouble("fat", 0.0).coerceIn(0.0, 400.0),
                    a.optDouble("carbs", 0.0).coerceIn(0.0, 800.0)
                )
            }
            "reminder" -> {
                val m = timeRe.find(a.optString("time").trim())
                val title = a.optString("title").trim()
                if (m == null || title.isEmpty()) null else {
                    val h = m.groupValues[1].toInt()
                    val min = m.groupValues[2].toInt()
                    if (h > 23 || min > 59) null else {
                        val minutes = h * 60 + min
                        val daily = a.optString("repeat") == "daily"
                        val date = if (daily) null else parseDate(a.optString("date"), today)
                            ?: if (minutes > now.hour * 60 + now.minute) today else today.plusDays(1)
                        JarvisAction.Reminder(title, minutes, date?.toEpochDay(), daily)
                    }
                }
            }
            else -> null
        }

    private fun parseDate(s: String, today: LocalDate): LocalDate? = when (s.trim().lowercase()) {
        "", "null" -> null
        "today", "сегодня" -> today
        "tomorrow", "завтра" -> today.plusDays(1)
        else -> try {
            LocalDate.parse(s.trim())
        } catch (_: Exception) {
            null
        }
    }

    private val yes = Regex("""^(да|ага|угу|давай|конечно|ок|окей|хорошо|подтверждаю|верно|сделай|делай|yes)(?![\p{L}\p{N}])""")
    private val no = Regex("""^(нет|не надо|отмена|отмени|стоп|не нужно|no)(?![\p{L}\p{N}])""")

    /** true = да, false = нет, null = это не ответ на вопрос. */
    fun yesNo(text: String): Boolean? {
        val t = text.trim().lowercase().trimEnd('.', '!', ',')
        return when {
            yes.containsMatchIn(t) -> true
            no.containsMatchIn(t) -> false
            else -> null
        }
    }
}
