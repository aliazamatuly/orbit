package com.example.calories.domain

import com.example.calories.data.DayTotal
import com.example.calories.data.WeightEntry
import kotlin.math.abs
import kotlin.math.roundToInt

data class WeeklyStats(
    val daysLogged: Int,
    val avgKcal: Int,
    val avgProtein: Int,
    val daysOverGoal: Int,
    val weightChange: Double?
) {
    /** Короткий текст для уведомления и карточки. */
    fun summary(goals: Goals): String {
        if (daysLogged == 0) return "За неделю нет записей. Начни с одного фото за день, этого уже достаточно."
        val parts = mutableListOf(
            "Записей: $daysLogged из 7 дней",
            "в среднем $avgKcal ккал (цель ${goals.kcal})",
            "белок $avgProtein г (цель ${goals.protein})"
        )
        if (daysOverGoal > 0) parts += "выше цели: $daysOverGoal дн."
        weightChange?.let {
            val r = (it * 10).roundToInt() / 10.0
            parts += "вес " + (if (r <= 0) "−" else "+") + abs(r) + " кг"
        }
        return parts.joinToString(", ") + "."
    }

    companion object {
        fun compute(totals: List<DayTotal>, weights: List<WeightEntry>, todayEpochDay: Long, goals: Goals): WeeklyStats {
            val from = todayEpochDay - 6
            val week = totals.filter { it.day in from..todayEpochDay && it.kcal > 0 }
            val n = week.size
            val weekWeights = weights.filter { it.day >= todayEpochDay - 7 }
            val before = weights.lastOrNull { it.day < from }
            val change = when {
                weekWeights.isNotEmpty() && before != null -> weekWeights.last().kg - before.kg
                weekWeights.size >= 2 -> weekWeights.last().kg - weekWeights.first().kg
                else -> null
            }
            return WeeklyStats(
                daysLogged = n,
                avgKcal = if (n > 0) week.sumOf { it.kcal } / n else 0,
                avgProtein = if (n > 0) (week.sumOf { it.protein } / n).roundToInt() else 0,
                daysOverGoal = week.count { it.kcal > goals.kcal + 100 },
                weightChange = change
            )
        }
    }
}
