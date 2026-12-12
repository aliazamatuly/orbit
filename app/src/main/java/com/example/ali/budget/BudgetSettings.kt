package com.example.ali.budget

import android.content.Context
import java.time.LocalDate

/**
 * Правила бюджета, о которых договорились в чате «Бюджет на неделю, Малайзия»:
 * неделя с понедельника по воскресенье, 25 000 ₸ на неделю, 100 000 ₸ на месяц
 * (пришли 5 декабря, хватить должно до 4 января), курс 1 RM = 113 ₸.
 * Всё меняется в настройках бюджета.
 */
data class BudgetConfig(
    val weeklyLimit: Double = 25_000.0,
    val poolAmount: Double = 100_000.0,
    val poolStart: LocalDate = LocalDate.of(2026, 12, 5),
    val poolEnd: LocalDate = LocalDate.of(2027, 1, 4),
    val rate: Double = 113.0,
    /** Валюта, в которой по умолчанию вводится трата: "MYR" или "KZT". */
    val inputCurrency: String = "MYR"
)

class BudgetSettings(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("budget_settings", Context.MODE_PRIVATE)

    fun load(): BudgetConfig {
        val d = BudgetConfig()
        return BudgetConfig(
            weeklyLimit = p.getFloat("weekly", d.weeklyLimit.toFloat()).toDouble(),
            poolAmount = p.getFloat("pool", d.poolAmount.toFloat()).toDouble(),
            poolStart = p.getLong("start", d.poolStart.toEpochDay()).let(LocalDate::ofEpochDay),
            poolEnd = p.getLong("end", d.poolEnd.toEpochDay()).let(LocalDate::ofEpochDay),
            rate = p.getFloat("rate", d.rate.toFloat()).toDouble(),
            inputCurrency = p.getString("cur", d.inputCurrency) ?: d.inputCurrency
        )
    }

    fun save(c: BudgetConfig) {
        p.edit()
            .putFloat("weekly", c.weeklyLimit.toFloat())
            .putFloat("pool", c.poolAmount.toFloat())
            .putLong("start", c.poolStart.toEpochDay())
            .putLong("end", c.poolEnd.toEpochDay())
            .putFloat("rate", c.rate.toFloat())
            .putString("cur", c.inputCurrency)
            .apply()
    }

    /** Траты из уведомлений банка: "ask" (спрашивать) или "auto" (записывать сразу). */
    var autoMode: String
        get() = p.getString("autoMode", "ask") ?: "ask"
        set(v) = p.edit().putString("autoMode", v).apply()

    /** Когда последний раз меняли курс (epochDay), 0 = не меняли. */
    var rateUpdated: Long
        get() = p.getLong("rateUpdated", 0L)
        set(v) = p.edit().putLong("rateUpdated", v).apply()

    var seeded: Boolean
        get() = p.getBoolean("seeded", false)
        set(v) = p.edit().putBoolean("seeded", v).apply()
}
