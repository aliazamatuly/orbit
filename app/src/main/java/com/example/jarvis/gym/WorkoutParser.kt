package com.example.jarvis.gym

data class ParsedSet(val weightKg: Double, val reps: Int)
data class ParsedExercise(val name: String, val sets: List<ParsedSet>)

/**
 * Разбирает запись тренировки, набранную текстом или голосом.
 * Примеры:
 *  «жим лёжа 60 на 8, 62.5 на 6, 62.5 на 5»
 *  «присед 80x5x3»               (вес x повторы x подходы)
 *  «тяга 70 кг 3 по 8»           (вес, подходы по повторы)
 *  «подтягивания 10, 8, 7»       (только повторы, свой вес)
 *  «отжимания 3 по 15»
 * Несколько упражнений: с новой строки или через «;».
 */
object WorkoutParser {

    private const val NUM = """\d+(?:[.,]\d+)?"""
    private const val SEP = """(?:на|x|х|×|\*)"""
    private const val KG = """(?:\s*кг)?"""

    private val setRegex = Regex(
        listOf(
            """(?<aw>$NUM)$KG\s*$SEP\s*(?<ar>\d+)\s*$SEP\s*(?<as>\d+)""",
            """(?<bw>$NUM)$KG\s+(?<bs>\d+)\s*(?:подхода|подходов|подход)?\s*по\s*(?<br>\d+)""",
            """(?<cw>$NUM)$KG\s*$SEP\s*(?<cr>\d+)""",
            """(?<ds>\d+)\s*(?:подхода|подходов|подход)?\s*по\s*(?<dr>\d+)"""
        ).joinToString("|"),
        RegexOption.IGNORE_CASE
    )
    private val bareNumber = Regex("""\d+""")
    private val firstDigit = Regex("""\d""")

    fun parse(input: String): List<ParsedExercise> =
        input.split('\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { parseOne(it) }

    private fun parseOne(chunk: String): ParsedExercise? {
        val digit = firstDigit.find(chunk) ?: return null
        val name = chunk.substring(0, digit.range.first)
            .trim().trimEnd(':', '-', '—', ',', '.').trim()
            .replaceFirstChar { it.uppercase() }
        if (name.isEmpty()) return null
        val rest = chunk.substring(digit.range.first)

        val sets = mutableListOf<ParsedSet>()
        for (m in setRegex.findAll(rest)) {
            val g = m.groups
            when {
                g["aw"] != null -> repeat(g["as"]!!.value.toInt().coerceIn(1, 20)) {
                    sets += ParsedSet(num(g["aw"]!!.value), g["ar"]!!.value.toInt())
                }
                g["bw"] != null -> repeat(g["bs"]!!.value.toInt().coerceIn(1, 20)) {
                    sets += ParsedSet(num(g["bw"]!!.value), g["br"]!!.value.toInt())
                }
                g["cw"] != null -> sets += ParsedSet(num(g["cw"]!!.value), g["cr"]!!.value.toInt())
                g["ds"] != null -> repeat(g["ds"]!!.value.toInt().coerceIn(1, 20)) {
                    sets += ParsedSet(0.0, g["dr"]!!.value.toInt())
                }
            }
        }
        if (sets.isEmpty()) {
            bareNumber.findAll(rest).forEach { sets += ParsedSet(0.0, it.value.toInt()) }
        }
        return if (sets.isEmpty()) null else ParsedExercise(name, sets)
    }

    private fun num(s: String): Double = s.replace(',', '.').toDouble()

    fun formatWeight(w: Double): String =
        if (w == 0.0) "свой вес" else if (w % 1.0 == 0.0) w.toLong().toString() else w.toString()

    fun formatSets(sets: List<ParsedSet>): String =
        sets.joinToString(", ") { if (it.weightKg == 0.0) "${it.reps}" else "${formatWeight(it.weightKg)}×${it.reps}" }

    /** Оценка разового максимума по формуле Эпли. */
    fun estimated1Rm(weightKg: Double, reps: Int): Double =
        if (reps <= 1) weightKg else weightKg * (1 + reps / 30.0)
}
