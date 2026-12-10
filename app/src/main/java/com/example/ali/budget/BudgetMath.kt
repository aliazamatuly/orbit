package com.example.ali.budget

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/** Категория трат. key совпадает с веб-трекером, чтобы можно было перенести его данные. */
enum class Category(val key: String, val label: String, val icon: ImageVector, val color: Long) {
    SHOP("shop", "Продукты", Icons.Filled.ShoppingCart, 0xFF7BCB9A),
    FOOD("food", "Кафе/еда", Icons.Filled.Restaurant, 0xFFE8B86A),
    LAUNDRY("laundry", "Стирка", Icons.Filled.LocalLaundryService, 0xFF8AB4F8),
    TRANSPORT("transport", "Транспорт", Icons.Filled.DirectionsCar, 0xFFB7A6E8),
    CLOTHES("clothes", "Одежда", Icons.Filled.Checkroom, 0xFF7FC8C0),
    TRANSFER("transfer", "Переводы", Icons.Filled.SwapHoriz, 0xFF9AA3B2),
    OTHER("other", "Другое", Icons.Filled.MoreHoriz, 0xFFD9A0B0);

    companion object {
        fun of(key: String?): Category = entries.firstOrNull { it.key == key } ?: OTHER

        /** Для голоса и Jarvis: понимаем русские и английские слова. */
        fun guess(text: String?): Category {
            val t = text.orEmpty().lowercase()
            return when {
                t.isBlank() -> OTHER
                listOf("стир", "laundry", "суш").any { it in t } -> LAUNDRY
                listOf("такси", "grab", "автобус", "bus", "транспорт", "transport", "бензин").any { it in t } -> TRANSPORT
                listOf("одежд", "clothes", "футбол", "штан", "кросс").any { it in t } -> CLOTHES
                listOf("перевод", "transfer").any { it in t } -> TRANSFER
                listOf("кафе", "food", "обед", "ужин", "завтрак", "лагман", "еда", "кофе", "доставк", "ресторан").any { it in t } -> FOOD
                listOf("магаз", "shop", "продукт", "speedmart", "econsave", "eleven", "mart", "супермаркет").any { it in t } -> SHOP
                else -> entries.firstOrNull { it.key == t || it.label.lowercase() == t } ?: OTHER
            }
        }
    }
}

/** Всё, что показывает главный экран бюджета. Считается чистой функцией, без Android. */
data class BudgetSummary(
    val today: LocalDate,
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val weekSpent: Double,
    val weekLimit: Double,
    /** Пополнения за неделю: прибавляются к остатку. */
    val weekIncome: Double,
    val poolIncome: Double,
    val weekLeft: Double,
    val daysLeftInWeek: Int,
    val perDayWeek: Double,
    val todaySpent: Double,
    val poolSpent: Double,
    val poolAmount: Double,
    val poolLeft: Double,
    val daysLeftInPool: Int,
    val perDayPool: Double,
    val perWeekPool: Double,
    val poolEnd: LocalDate,
    val byCategoryWeek: List<Pair<Category, Double>>,
    val byCategoryPool: List<Pair<Category, Double>>,
    /** Последние недели (с понедельника), самая старая первой. */
    val weeks: List<Pair<LocalDate, Double>>
)

object BudgetMath {
    fun weekStart(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())

    fun summarize(everything: List<Expense>, c: BudgetConfig, today: LocalDate = LocalDate.now()): BudgetSummary {
        val ws = weekStart(today)
        val we = ws.plusDays(6)
        val incomes = everything.filter { it.isIncome }
        val all = everything.filter { !it.isIncome }
        val inWeek = all.filter { it.epochDay in ws.toEpochDay()..we.toEpochDay() }
        val weekSpent = inWeek.sumOf { it.amountKzt }
        val weekIncome = incomes.filter { it.epochDay in ws.toEpochDay()..we.toEpochDay() }.sumOf { it.amountKzt }
        val weekLeft = c.weeklyLimit - weekSpent + weekIncome
        val daysLeftWeek = (ChronoUnit.DAYS.between(today, we) + 1).toInt().coerceAtLeast(1)

        val inPool = all.filter { it.epochDay >= c.poolStart.toEpochDay() && it.epochDay <= c.poolEnd.toEpochDay() }
        val poolSpent = inPool.sumOf { it.amountKzt }
        val poolIncome = incomes.filter { it.epochDay >= c.poolStart.toEpochDay() && it.epochDay <= c.poolEnd.toEpochDay() }.sumOf { it.amountKzt }
        val poolLeft = c.poolAmount - poolSpent + poolIncome
        val daysLeftPool = (ChronoUnit.DAYS.between(today, c.poolEnd) + 1).toInt().coerceAtLeast(1)

        val weeks = (5 downTo 0).map { i ->
            val s = ws.minusWeeks(i.toLong())
            val e = s.plusDays(6)
            s to all.filter { it.epochDay in s.toEpochDay()..e.toEpochDay() }.sumOf { it.amountKzt }
        }

        return BudgetSummary(
            today = today,
            weekStart = ws,
            weekEnd = we,
            weekSpent = weekSpent,
            weekLimit = c.weeklyLimit,
            weekIncome = weekIncome,
            poolIncome = poolIncome,
            weekLeft = weekLeft,
            daysLeftInWeek = daysLeftWeek,
            perDayWeek = max(0.0, weekLeft) / daysLeftWeek,
            todaySpent = all.filter { it.epochDay == today.toEpochDay() }.sumOf { it.amountKzt },
            poolSpent = poolSpent,
            poolAmount = c.poolAmount,
            poolLeft = poolLeft,
            daysLeftInPool = daysLeftPool,
            perDayPool = max(0.0, poolLeft) / daysLeftPool,
            perWeekPool = max(0.0, poolLeft) / daysLeftPool * 7,
            poolEnd = c.poolEnd,
            byCategoryWeek = byCategory(inWeek),
            byCategoryPool = byCategory(inPool),
            weeks = weeks
        )
    }

    private fun byCategory(list: List<Expense>): List<Pair<Category, Double>> =
        list.groupBy { Category.of(it.category) }
            .map { (k, v) -> k to v.sumOf { it.amountKzt } }
            .sortedByDescending { it.second }

    /** «12 446 ₸» */
    fun kzt(v: Double): String {
        val n = NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru-RU")).format(v.roundToLong())
        return "$n ₸".replace(' ', '\u00A0').replace('\u202F', '\u00A0')  // неразрывные пробелы: число не рвётся на две строки
    }

    /** «−1 100 ₸» для отрицательных. */
    fun kztSigned(v: Double): String = if (v < 0) "−" + kzt(abs(v)) else kzt(v)

    /** «110.1 RM» */
    fun rm(kzt: Double, rate: Double): String = String.format(Locale.US, "%.1f RM", kzt / rate)

    /** Разбор суммы «3,80» / «3.8» / «1 200». */
    fun parseAmount(s: String): Double? =
        s.replace(',', '.').replace(" ", "").replace(" ", "").toDoubleOrNull()?.takeIf { it > 0 && it < 10_000_000 }
}
