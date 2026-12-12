package com.example.ali.todo

/**
 * Дело из списка «Что поделать?».
 * kind: hsk, python, religion, history_kz, history_world, news, gym, custom.
 * tag: от кого задание — «папа», «мама» или пусто.
 */
data class TodoTask(val title: String, val minutes: Int, val kind: String = "custom", val tag: String = "")

/** Срок из учёбы для выбора дела. */
data class PickDeadline(val title: String, val course: String, val dueAtMs: Long)

/** То, что показываем: одно дело. */
data class Suggestion(val title: String, val minutes: Int, val kind: String, val key: String, val tag: String = "")

/** Чистая логика кнопки «Что поделать?»: одно дело, а не список. */
object TaskPicker {
    val DEFAULT_TASKS = listOf(
        TodoTask("HSK — 20 минут", 20, "hsk", "мама"),
        TodoTask("Религия — 15 минут (Коран/намаз, по желанию)", 15, "religion", "папа"),
        TodoTask("Python — один урок курса", 25, "python"),
        TodoTask("История Казахстана — одна тема", 20, "history_kz", "папа"),
        TodoTask("Новости — прочитать дайджест и выбрать одну для папы", 10, "news", "папа"),
        TodoTask("Зал / записать тренировку", 20, "gym"),
        TodoTask("Всемирная история — одна тема", 20, "history_world", "папа")
    )

    private val trigger = Regex(
        "^(мне\\s+)?(очень\\s+|так\\s+)?скучно|^(что|чем)\\s+(бы\\s+)?(мне\\s+)?(по)?(делать|заняться)|^нечего\\s+делать|^что\\s+поделать"
    )

    /** «мне скучно», «что поделать», «чем заняться» — короткие фразы, не длинные вопросы. */
    fun isTrigger(text: String): Boolean {
        val t = text.lowercase().replace('ё', 'е').trim().trimEnd('?', '!', '.', ' ')
        return t.length <= 40 && trigger.containsMatchIn(t)
    }

    /**
     * Очередь дел: сначала несданные сроки в ближайшие 48 часов (самый ранний первым),
     * потом свой список, начиная с [rotation], чтобы не начинать каждый раз с одного и того же.
     * Один и тот же вид не идёт два раза подряд и не повторяет [lastKind] (последнее сделанное).
     * [doneKeys] — что уже сделано в этот раз, их не показываем.
     */
    fun queue(
        deadlines: List<PickDeadline>,
        tasks: List<TodoTask>,
        nowMs: Long,
        rotation: Int,
        doneKeys: Set<String> = emptySet(),
        lastKind: String? = null
    ): List<Suggestion> {
        val horizon = nowMs + 48L * 3600_000L
        val urgent = deadlines
            .filter { it.dueAtMs in nowMs..horizon }
            .sortedBy { it.dueAtMs }
            .map { d ->
                val name = if (d.course.isBlank()) d.title else "${d.course}: ${d.title}"
                Suggestion(name, 25, "deadline", "d:${d.course}:${d.title}:${d.dueAtMs}")
            }
            .filter { it.key !in doneKeys }
        val list = tasks.filter { it.title.isNotBlank() }
        val rotated = if (list.isEmpty()) emptyList() else {
            val start = Math.floorMod(rotation, list.size)
            list.drop(start) + list.take(start)
        }
        val own = rotated
            .map { Suggestion(it.title, it.minutes.coerceIn(5, 120), it.kind, "t:${it.title}", it.tag) }
            .filter { it.key !in doneKeys }
        return urgent + spread(own, lastKind)
    }

    /** Переставляет так, чтобы один и тот же вид не шёл два раза подряд. «custom» можно подряд. */
    fun spread(list: List<Suggestion>, lastKind: String? = null): List<Suggestion> {
        val left = list.toMutableList()
        val out = ArrayList<Suggestion>(list.size)
        var prev = lastKind
        while (left.isNotEmpty()) {
            val i = left.indexOfFirst { it.kind == "custom" || it.kind != prev }.takeIf { it >= 0 } ?: 0
            val s = left.removeAt(i)
            out += s
            prev = s.kind
        }
        return out
    }

    /** Что показать после «Сделал». */
    fun afterDone(doneToday: Int): String? =
        if (doneToday >= 3) "На сегодня хватит, отдыхай. Если хочется, можно ещё одно." else null

    /** Сколько дней подряд (до сегодня включительно или до вчера) было хотя бы одно дело. */
    fun streak(doneDays: Set<Long>, today: Long): Int {
        var d = if (today in doneDays) today else today - 1
        var n = 0
        while (d in doneDays) { n++; d-- }
        return n
    }

    /** Список дел строкой для хранения: «минуты|вид|метка|название» на строку. */
    fun encode(tasks: List<TodoTask>): String =
        tasks.joinToString("\n") { "${it.minutes}|${it.kind}|${it.tag.replace('|', ' ')}|${it.title.replace('\n', ' ')}" }

    fun decode(s: String?): List<TodoTask> {
        if (s == null) return DEFAULT_TASKS
        return s.lines().mapNotNull { line ->
            val f = line.split('|', limit = 4)
            when {
                f.size == 4 && f[3].isNotBlank() -> TodoTask(f[3], f[0].toIntOrNull() ?: 20, f[1].ifBlank { "custom" }, f[2])
                f.size == 3 && f[2].isNotBlank() -> TodoTask(f[2], f[0].toIntOrNull() ?: 20, f[1].ifBlank { "custom" })
                else -> null
            }
        }
    }
}
