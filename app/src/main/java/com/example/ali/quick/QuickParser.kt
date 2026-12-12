package com.example.ali.quick

import com.example.jarvis.gym.WorkoutParser

/** Что можно записать одной строкой, без интернета. */
sealed class QuickItem {
    /** currency null = валюта ввода из настроек бюджета. */
    data class Expense(val amount: Double, val currency: String?, val note: String) : QuickItem()
    data class Income(val amount: Double, val currency: String?, val note: String) : QuickItem()
    data class Water(val ml: Int) : QuickItem()
    data class Food(val kcal: Int, val name: String) : QuickItem()
    data class Workout(val text: String) : QuickItem()
}

/**
 * Быстрая строка: «-18 rm обед», «18 рм обед», «+50000», «пришло 50 000 тг»,
 * «+250 вода», «550 ккал курица рис», «жим 60x8 62.5x6».
 * Не понял — null, тогда строка уходит в Jarvis. Чистая логика, проверяется тестами.
 */
object QuickParser {
    private val water1 = Regex("""^\+?\s*(\d{2,4})\s*(?:мл|ml)?\s*(?:вод\p{L}*|water)(?!\p{L})""")
    private val water2 = Regex("""^(?:вод\p{L}*|water)\s*\+?\s*(\d{2,4})\s*(?:мл|ml)?$""")
    private val kcal = Regex("""(\d{2,4})\s*(?:ккал|kcal|кал(?!\p{L}))""")
    private val setSep = Regex("""\d+(?:[.,]\d+)?\s*(?:кг\s*)?(?:x|х|×|\*|на)\s*\d+|\d+\s*по\s*\d+""")
    private val amountRe = Regex("""(\d{1,3}(?:[  ]\d{3})+|\d+)(?:[.,](\d{1,2}))?(?!\d)""")
    private val myr = Regex("""(?<![\p{L}])(?:rm|рм|myr|ринг\p{L}*)(?![\p{L}])""")
    private val kzt = Regex("""(?:₸|(?<![\p{L}])(?:тг|тенге|kzt|т)(?![\p{L}]))""")
    private val incomeWords = Regex("""(?<![\p{L}])(?:пришл\p{L}*|получил\p{L}*|пополн\p{L}*|зарплат\p{L}*|стипенд\p{L}*|вернул\p{L}*|скинул\p{L}* мне|перевел\p{L}* мне|перевёл\p{L}* мне)""")

    fun parse(raw: String): QuickItem? {
        val t = raw.trim().lowercase().replace('−', '-').replace(Regex("""\s+"""), " ")
        if (t.isEmpty()) return null

        (water1.find(t) ?: water2.find(t))?.let { m ->
            val ml = m.groupValues[1].toInt()
            if (ml in 50..3000) return QuickItem.Water(ml)
        }

        kcal.find(t)?.let { m ->
            val k = m.groupValues[1].toInt()
            if (k in 10..5000) {
                val name = t.removeRange(m.range).trim().trimStart('+', '-').trim()
                    .replace(Regex("""^(?:съел\p{L}*|выпил\p{L}*)\s*"""), "").trim(' ', ',', '.', '-', '·')
                return QuickItem.Food(k, name.ifBlank { "Еда" }.replaceFirstChar { it.uppercase() })
            }
        }

        val hasCurrency = myr.containsMatchIn(t) || kzt.containsMatchIn(t)
        if (!hasCurrency && setSep.containsMatchIn(t) && t.first().isLetter() && WorkoutParser.parse(t).isNotEmpty()) {
            return QuickItem.Workout(raw.trim())
        }

        val m = amountRe.find(t) ?: return null
        val amount = (m.groupValues[1].replace(" ", "").replace(" ", "") +
            (m.groupValues[2].takeIf { it.isNotEmpty() }?.let { ".$it" } ?: "")).toDoubleOrNull() ?: return null
        if (amount <= 0 || amount >= 10_000_000) return null

        val plus = t.startsWith("+")
        val minus = t.startsWith("-")
        val incomeWord = incomeWords.containsMatchIn(t)
        val startsWithNumber = t.first().isDigit()
        if (!plus && !minus && !incomeWord && !hasCurrency && !startsWithNumber) return null

        val currency = when {
            myr.containsMatchIn(t) -> "MYR"
            kzt.containsMatchIn(t) -> "KZT"
            else -> null
        }
        val note = t.removeRange(m.range)
            .replace(myr, " ").replace(kzt, " ").replace(incomeWords, " ")
            .trimStart('+', '-').replace(Regex("""\s+"""), " ").trim(' ', ',', '.', '-', '·', ':')
        return if (plus || incomeWord) QuickItem.Income(amount, currency, note) else QuickItem.Expense(amount, currency, note)
    }
}
