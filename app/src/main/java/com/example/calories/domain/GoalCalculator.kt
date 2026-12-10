package com.example.calories.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Profile(
    val male: Boolean = true,
    val age: Int = 20,
    val heightCm: Int = 177,
    val weightKg: Double = 108.0,
    /** Коэффициент активности: 1.2 / 1.375 / 1.55 / 1.725 */
    val activity: Double = 1.375,
    /** Дефицит калорий в день для похудения */
    val deficit: Int = 500,
    /** Ходит в зал: больше белка, чтобы сохранять мышцы при похудении */
    val gym: Boolean = true
)

data class Goals(
    val kcal: Int,
    val protein: Int,
    val fat: Int,
    val carbs: Int,
    val waterMl: Int
)

/**
 * Простая общая оценка по формуле Миффлина — Сан Жеора.
 * Это не медицинская рекомендация.
 */
object GoalCalculator {

    fun bmr(p: Profile): Double =
        10 * p.weightKg + 6.25 * p.heightCm - 5 * p.age + if (p.male) 5 else -161

    /** Сколько тратится в день с учётом активности (поддержание веса). */
    fun maintenance(p: Profile): Int = (bmr(p) * p.activity).roundToInt()

    /** Нижняя граница, ниже которой без врача опускаться не стоит. */
    fun minimumKcal(p: Profile): Int = if (p.male) 1500 else 1200

    fun bmi(heightCm: Int, weightKg: Double): Double {
        val m = heightCm / 100.0
        return if (m <= 0) 0.0 else weightKg / (m * m)
    }

    /** Примерная скорость похудения, кг в неделю (7700 ккал ≈ 1 кг). */
    fun weeklyLossKg(p: Profile, targetKcal: Int): Double =
        max(0, maintenance(p) - targetKcal) * 7 / 7700.0

    fun calculate(p: Profile): Goals {
        val raw = max(maintenance(p) - p.deficit, minimumKcal(p))
        val kcal = (raw / 50.0).roundToInt() * 50
        // Белок: в зале ~2 г на кг «нормального» веса (ИМТ 25), иначе ~1.2 г на кг; не больше 35% калорий
        val referenceKg = 25.0 * (p.heightCm / 100.0) * (p.heightCm / 100.0)
        val proteinTarget = if (p.gym) min(1.6 * p.weightKg, 2.0 * referenceKg) else 1.2 * p.weightKg
        val protein = (min(proteinTarget, kcal * 0.35 / 4) / 5.0).roundToInt() * 5
        val fat = (kcal * 0.30 / 9).roundToInt()
        val carbs = max(0, ((kcal - protein * 4 - fat * 9) / 4.0).roundToInt())
        val water = ((p.weightKg * 30 / 250.0).roundToInt() * 250).coerceIn(2000, 3500)
        return Goals(kcal, protein, fat, carbs, water)
    }
}
