package com.example.ali.budget

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.roundToInt

class BudgetRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dao = BudgetDatabase.get(appContext).dao()
    private val settingsStore = BudgetSettings(appContext)
    internal val daoForAuto get() = dao
    val settings get() = settingsStore

    val pending: Flow<List<PendingTx>> = dao.observePending()

    private val _config = MutableStateFlow(settingsStore.load())
    val config: StateFlow<BudgetConfig> = _config

    val expenses: Flow<List<Expense>> = dao.observeAll()

    fun saveConfig(c: BudgetConfig) {
        if (c.rate != _config.value.rate) settingsStore.rateUpdated = java.time.LocalDate.now().toEpochDay()
        settingsStore.save(c)
        _config.value = c
    }

    /** Записать трату. amount в валюте currency ("KZT" или "MYR"). */
    suspend fun add(
        amount: Double,
        currency: String,
        category: Category,
        note: String,
        day: LocalDate = LocalDate.now(),
        source: String = "manual",
        isIncome: Boolean = false
    ): Expense {
        val rate = _config.value.rate
        val kzt = if (currency == "MYR") amount * rate else amount
        val e = Expense(
            epochDay = day.toEpochDay(),
            amountKzt = (kzt * 100).roundToInt() / 100.0,
            category = if (isIncome) "income" else category.key,
            note = note.trim(),
            originalAmount = amount,
            originalCurrency = currency,
            source = source,
            isIncome = isIncome
        )
        val id = dao.insert(e)
        return e.copy(id = id)
    }

    suspend fun restore(e: Expense) {
        dao.insert(e)
    }

    suspend fun update(e: Expense) = dao.update(e)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun all(): List<Expense> = dao.getAll()

    /** «Записать» для траты из уведомления. */
    suspend fun confirmPending(id: Long): Expense? {
        val p = dao.getPending(id) ?: return null
        dao.deletePending(id)
        return add(p.amount, p.currency, Category.guess(p.merchant), p.merchant, source = "auto", isIncome = p.isIncome)
    }

    suspend fun dismissPending(id: Long) = dao.deletePending(id)

    suspend fun summary(today: LocalDate = LocalDate.now()): BudgetSummary =
        BudgetMath.summarize(dao.getAll(), _config.value, today)

    /** Первые траты из выписки Kaspi (5–9 декабря), без переводов от бабушки и оплаты учёбы. */
    suspend fun seedIfNeeded() {
        if (settingsStore.seeded) return
        if (dao.count() == 0) {
            val seed = listOf(
                Triple("b1", "2026-12-05", Triple(2025.89, "shop", "KK Mart")),
                Triple("b2", "2026-12-06", Triple(6351.18, "shop", "Econsave")),
                Triple("b3", "2026-12-06", Triple(345.0, "transfer", "Перевод: Алишер Т.")),
                Triple("b4", "2026-12-06", Triple(1692.1, "other", "Жижа для одноразки")),
                Triple("b5", "2026-12-06", Triple(3129.23, "shop", "99 Speedmart")),
                Triple("b6", "2026-12-07", Triple(468.23, "shop", "KK Mart")),
                Triple("b7", "2026-12-07", Triple(1668.92, "food", "Лагман (Leading Dream)")),
                Triple("b8", "2026-12-07", Triple(834.46, "shop", "7-Eleven")),
                Triple("b9", "2026-12-07", Triple(2795.45, "shop", "99 Speedmart")),
                Triple("b10", "2026-12-07", Triple(723.2, "shop", "Сушняк (Supermom)")),
                Triple("b11", "2026-12-08", Triple(1747.65, "food", "Madplate")),
                Triple("b12", "2026-12-08", Triple(1845.26, "shop", "99 Speedmart")),
                Triple("b13", "2026-12-08", Triple(390.43, "shop", "7-Eleven")),
                Triple("b14", "2026-12-08", Triple(437.25, "laundry", "Стирка (S3)")),
                Triple("b15", "2026-12-08", Triple(437.25, "laundry", "Стирка (S3)")),
                Triple("b16", "2026-12-08", Triple(573.6, "laundry", "Стирка (S3)")),
                Triple("b18", "2026-12-08", Triple(30.04, "other", "Курсовая разница (мелочь)")),
                Triple("b17", "2026-12-09", Triple(545.39, "shop", "KK Mart")),
                Triple("b19", "2026-12-09", Triple(56.49, "other", "Курсовая разница (мелочь)"))
            )
            dao.insertAll(seed.mapIndexed { i, (id, d, v) ->
                Expense(
                    epochDay = LocalDate.parse(d).toEpochDay(),
                    amountKzt = v.first,
                    category = v.second,
                    note = v.third,
                    source = "bank",
                    extId = "web-$id",
                    createdAt = 1_765_000_000_000L + i
                )
            })
        }
        settingsStore.seeded = true
    }

    /**
     * Перенос данных из веб-трекера «Бюджет недели» (кнопка «Скопировать копию данных»).
     * Возвращает, сколько новых трат добавлено. Уже перенесённые не задваиваются.
     */
    suspend fun importWebTracker(json: String): Result<Int> = runCatching {
        val o = JSONObject(json.trim())
        val set = o.optJSONObject("set")
        val tx = o.getJSONArray("tx")
        if (set != null) {
            val c = _config.value
            saveConfig(
                c.copy(
                    weeklyLimit = set.optDouble("weekly", c.weeklyLimit),
                    poolAmount = set.optDouble("pool", c.poolAmount),
                    rate = set.optDouble("rate", c.rate),
                    poolStart = set.optString("start").takeIf { it.isNotBlank() }?.let(LocalDate::parse) ?: c.poolStart,
                    poolEnd = set.optString("poolEnd").takeIf { it.isNotBlank() }?.let(LocalDate::parse) ?: c.poolEnd
                )
            )
        }
        val list = (0 until tx.length()).map { i ->
            val t = tx.getJSONObject(i)
            val orig = t.optString("o")
            val rm = Regex("""([\d.]+)\s*RM""").find(orig)?.groupValues?.get(1)?.toDoubleOrNull()
            Expense(
                epochDay = LocalDate.parse(t.getString("d")).toEpochDay(),
                amountKzt = t.getDouble("a"),
                category = Category.of(t.optString("c")).key,
                note = t.optString("n"),
                originalAmount = rm ?: t.getDouble("a"),
                originalCurrency = if (rm != null) "MYR" else "KZT",
                source = if (t.optString("m") == "bank") "bank" else "web",
                extId = "web-" + t.getString("id"),
                createdAt = 1_765_000_000_000L + i
            )
        }
        dao.insertAll(list).count { it != -1L }
    }

    /** Частые траты для кнопок «в одно касание»: одинаковое название, категория и сумма. */
    fun frequent(all: List<Expense>, limit: Int = 6): List<Expense> =
        all.filter { it.source != "bank" && it.source != "auto" && !it.isIncome && it.note.isNotBlank() }
            .groupBy { Triple(it.note.lowercase(), it.category, it.originalAmount to it.originalCurrency) }
            .entries
            .sortedWith(compareByDescending<Map.Entry<Triple<String, String, Pair<Double, String>>, List<Expense>>> { it.value.size }
                .thenByDescending { e -> e.value.maxOf { it.createdAt } })
            .take(limit)
            .map { it.value.first() }
}
