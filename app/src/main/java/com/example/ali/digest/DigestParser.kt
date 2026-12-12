package com.example.ali.digest

/** Одна новость дайджеста. */
data class DigestItem(val topic: String, val text: String, val url: String, val forDad: Boolean)

/**
 * Чистая логика дайджеста без Android: текст запроса, разбор ответа, хранение строкой.
 * Ответ модели построчный: «тема || новость || домен || ссылка || папа».
 */
object DigestParser {
    val DEFAULT_TOPICS = listOf(
        "Малайзия",
        "Китай",
        "Искусственный интеллект",
        "Стажировки и работа для студентов (Малайзия, Казахстан, удалёнка)",
        "Скидки и бесплатное для студентов"
    )

    fun prompt(topics: List<String>, dateText: String): String = """
Сегодня $dateText. Найди в Google самые свежие новости (за последние 1–2 дня) по темам:
${topics.joinToString("\n") { "- $it" }}

Выбери 6 самых полезных и интересных для студента из Казахстана, который учится в Малайзии.
Ровно одна новость должна подходить, чтобы рассказать отцу-инженеру нефтегазовой отрасли: экономика, бизнес,
что производит и продаёт Малайзия, торговля с Казахстаном, идеи, что можно привезти в Казахстан.

Ответ: только строки, по одной новости на строку, без нумерации и без пояснений, в формате
тема || новость одним коротким предложением по-русски || домен источника || полная ссылка на статью || папа
В последнем поле пиши «папа» только для той одной новости для отца, у остальных «-».
Тему пиши коротко, одним-двумя словами (например: Малайзия, Китай, ИИ, Стажировки, Скидки).
""".trim()

    /**
     * Разбирает ответ. [sources] — источники из поиска Google (название сайта, ссылка):
     * ссылка из поиска надёжнее той, что написала модель, поэтому сначала ищем там.
     */
    fun parse(raw: String, sources: List<Pair<String, String>> = emptyList()): List<DigestItem> {
        val items = raw.lineSequence()
            .map { it.trim().trimStart('-', '*', '•', ' ').trim() }
            .filter { it.contains("||") }
            .mapIndexedNotNull { i, line ->
                val f = line.split("||").map { it.trim().trim('*', '`', '"').trim() }
                if (f.size < 2) return@mapIndexedNotNull null
                val topic = f[0].removePrefix("[").removeSuffix("]").ifBlank { "Новости" }.take(30)
                val text = f[1].take(300)
                if (text.length < 8) return@mapIndexedNotNull null
                val domain = f.getOrNull(2).orEmpty().lowercase().removePrefix("www.")
                val modelUrl = f.getOrNull(3).orEmpty().takeIf { it.startsWith("http") }.orEmpty()
                val dad = f.getOrNull(4).orEmpty().lowercase().contains("пап")
                val fromSearch = sources.firstOrNull { (title, _) ->
                    domain.isNotEmpty() && title.lowercase().removePrefix("www.").let { it == domain || it.endsWith(".$domain") || domain.endsWith(".$it") }
                }?.second
                val url = fromSearch ?: modelUrl.ifEmpty { sources.getOrNull(i)?.second.orEmpty() }
                DigestItem(topic, text, url, dad)
            }
            .take(7)
            .toList()
        return exactlyOneForDad(items)
    }

    /** Ровно одна новость «рассказать папе»: лишние снимаем, если нет — выбираем по теме. */
    fun exactlyOneForDad(items: List<DigestItem>): List<DigestItem> {
        if (items.isEmpty()) return items
        val first = items.indexOfFirst { it.forDad }
        val pick = if (first >= 0) first else {
            val econ = Regex("малайз|эконом|бизнес|торгов|экспорт|казахст|нефт|газ|чип|производ")
            items.indexOfFirst { econ.containsMatchIn((it.topic + " " + it.text).lowercase()) }.takeIf { it >= 0 } ?: 0
        }
        return items.mapIndexed { i, it -> it.copy(forDad = i == pick) }
    }

    private const val F = '\u001F'
    private const val R = '\u001E'

    fun encode(items: List<DigestItem>): String =
        items.joinToString(R.toString()) { listOf(it.topic, it.text, it.url, if (it.forDad) "1" else "0").joinToString(F.toString()) { s -> s.replace(F, ' ').replace(R, ' ') } }

    fun decode(s: String?): List<DigestItem> {
        if (s.isNullOrEmpty()) return emptyList()
        return s.split(R).mapNotNull { row ->
            val f = row.split(F)
            if (f.size < 4) null else DigestItem(f[0], f[1], f[2], f[3] == "1")
        }
    }
}
