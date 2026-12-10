package com.example.ali.budget

/**
 * Разбирает текст уведомления банка или кошелька: сумма, валюта, где, трата это или пополнение.
 * Чистый Kotlin без Android, поэтому проверяется обычными тестами.
 */
object PaymentParser {

    data class Parsed(val amount: Double, val currency: String, val merchant: String, val isIncome: Boolean)

    /** Приложения, уведомления которых читаем. Остальные не трогаем вообще. */
    val PACKAGES = setOf(
        "kz.kaspi.mobile",
        "com.google.android.apps.walletnfcrel",
        "com.samsung.android.spay",
        "com.maybank2u.life",
        "my.com.tngdigital.ewallet"
    )

    /** Кошельки показывают только оплаты, поэтому без явного слова считаем это тратой. */
    private val WALLETS = setOf("com.google.android.apps.walletnfcrel", "com.samsung.android.spay")

    private val INCOME = listOf(
        "пополнение", "пополнен", "зачисление", "зачислен", "поступление", "поступил", "перевод от", "вам перевели",
        "получен", "возврат", "кэшбэк", "кешбэк", "cashback", "received", "top up", "top-up", "topup",
        "refund", "credited", "you got", "incoming"
    )
    private val EXPENSE = listOf(
        "покупка", "оплата", "списание", "списан", "перевод", "снятие", "платеж", "платёж",
        "payment", "purchase", "paid", "spent", "debited", "withdraw", "transaction", "transfer to"
    )
    /** Это не движение денег: остаток, коды, реклама. */
    private val IGNORE = listOf("код подтверждения", "одноразовый код", "otp", "verification code", "кредит одобрен", "акция", "скидк")

    private const val SP = "[ \\u00A0\\u202F]"
    private const val NUM =
        "\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?" +        // 1,500.00
            "|\\d{1,3}(?:$SP\\d{3})+(?:[.,]\\d{1,2})?" + // 1 500 / 100 000,50
            "|\\d+(?:[.,]\\d{1,2})?"                     // 1500 / 15,90 / 12.50
    private val CUR_AFTER = Regex("($NUM)$SP?(₸|тг\\.?|тенге|kzt|myr|rm|usd|\\$)(?![a-zа-я])", RegexOption.IGNORE_CASE)
    private val CUR_BEFORE = Regex("(?<![a-zа-я])(₸|kzt|myr|rm|usd|\\$)$SP?($NUM)", RegexOption.IGNORE_CASE)
    private val CUT = Regex("(доступно|баланс|остаток|balance|available|карта \\*|card \\*).*$", RegexOption.IGNORE_CASE)

    fun parse(text: String, pkg: String = ""): Parsed? {
        val raw = text.replace('\n', ' ').trim()
        if (raw.isBlank()) return null
        val low = raw.lowercase()
        if (IGNORE.any { it in low }) return null
        // Остаток и баланс отрезаем, чтобы не принять их за сумму
        val main = raw.replace(CUT, "").trim().ifBlank { raw }

        val after = CUR_AFTER.find(main)
        val before = CUR_BEFORE.find(main)
        val (numText, curText, range) = when {
            after != null && (before == null || after.range.first <= before.range.first) ->
                Triple(after.groupValues[1], after.groupValues[2], after.range)
            before != null -> Triple(before.groupValues[2], before.groupValues[1], before.range)
            else -> return null
        }
        val amount = number(numText) ?: return null
        if (amount <= 0.0 || amount > 50_000_000) return null
        val currency = when (curText.lowercase().trimEnd('.')) {
            "₸", "тг", "тенге", "kzt" -> "KZT"
            "rm", "myr" -> "MYR"
            else -> "USD"
        }

        val mainLow = main.lowercase()
        val isIncome = when {
            INCOME.any { it in mainLow } -> true
            EXPENSE.any { it in mainLow } -> false
            pkg in WALLETS -> false
            else -> return null
        }
        return Parsed(amount, currency, merchant(main, range), isIncome)
    }

    private fun number(s: String): Double? {
        var t = s.replace(Regex(SP), "")
        t = when {
            t.contains(',') && t.contains('.') -> t.replace(",", "")
            Regex("^\\d{1,3}(,\\d{3})+$").matches(t) -> t.replace(",", "")
            else -> t.replace(',', '.')
        }
        return t.toDoubleOrNull()
    }

    /** «в 99 SPEED MART», «at 7-Eleven», иначе то, что идёт после суммы. */
    private fun merchant(text: String, amountRange: IntRange): String {
        val prep = Regex("(?:^|\\s)(?:в|на|at|to|from|от)\\s+(.+)$", RegexOption.IGNORE_CASE)
        val tail = text.substring((amountRange.last + 1).coerceAtMost(text.length)).trim()
        val fromPrep = prep.find(tail)?.groupValues?.get(1)
        val name = (fromPrep ?: tail).trim().trim('.', ',', ';', ':', '-', '—', '·').trim()
        return name.take(40)
    }
}
