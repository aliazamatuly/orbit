@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.ali.budget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ali.ui.AliColors
import com.example.ali.ui.AliSubTabs
import com.example.ali.ui.SubTab
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ru = Locale.forLanguageTag("ru-RU")
private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", ru)
private val shortFmt = DateTimeFormatter.ofPattern("d MMMM", ru)
private val inputFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Вкладка «Бюджет»: сколько осталось на неделю и на месяц, запись трат за пару секунд. */
@Composable
fun BudgetRoot(vm: BudgetViewModel, spendRequest: Int = 0, onSpendHandled: () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val summary by vm.summary.collectAsState()
    val config by vm.config.collectAsState()
    val expenses by vm.expenses.collectAsState()
    val frequent by vm.frequent.collectAsState()
    val pending by vm.pending.collectAsState()

    LaunchedEffect(Unit) { vm.refreshDay() }
    LaunchedEffect(spendRequest) { if (spendRequest > 0) tab = 0 }

    fun message(text: String, undo: (() -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(text, actionLabel = if (undo != null) "Отменить" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }

    val onAdded: (Expense) -> Unit = { e ->
        val sign = if (e.isIncome) "+" else "−"
        message("$sign${BudgetMath.kzt(e.amountKzt)} · ${e.note.ifBlank { if (e.isIncome) "Пополнение" else Category.of(e.category).label }}") { vm.delete(e) }
    }
    val onDelete: (Expense) -> Unit = { e ->
        vm.delete(e)
        message("Удалено: ${e.note.ifBlank { if (e.isIncome) "Пополнение" else Category.of(e.category).label }}") { vm.restore(e) }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AliSubTabs(
                tabs = listOf(
                    SubTab(0, "Неделя", Icons.Filled.AccountBalanceWallet),
                    SubTab(1, "История", Icons.AutoMirrored.Filled.List),
                    SubTab(2, "Куда уходят", Icons.Filled.PieChart),
                    SubTab(3, "Настройки", Icons.Filled.Settings)
                ),
                selected = tab,
                onSelect = { tab = it }
            )
        }
    ) { padding ->
        androidx.compose.animation.Crossfade(targetState = tab, modifier = Modifier.padding(padding), label = "budgetTab") { shownTab ->
            when (shownTab) {
                0 -> WeekScreen(summary, config, expenses, frequent, pending, spendRequest, onSpendHandled, vm, onAdded, onDelete)
                1 -> HistoryScreen(expenses, config, onDelete, vm::update)
                2 -> AnalyticsScreen(summary)
                else -> BudgetSettingsScreen(config, vm, ::message)
            }
        }
    }
}

// ---------------------------------------------------------------- Неделя

@Composable
private fun WeekScreen(
    s: BudgetSummary,
    c: BudgetConfig,
    expenses: List<Expense>,
    frequent: List<Expense>,
    pending: List<PendingTx>,
    spendRequest: Int,
    onSpendHandled: () -> Unit,
    vm: BudgetViewModel,
    onAdded: (Expense) -> Unit,
    onDelete: (Expense) -> Unit
) {
    val weekItems = expenses.filter { it.epochDay >= s.weekStart.toEpochDay() && it.epochDay <= s.weekEnd.toEpochDay() }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { com.example.ali.quick.QuickCaptureBar(hint = "Быстро: -18 обед, +50000") }
        item { HeroCard(s, c) }
        if (pending.isNotEmpty()) {
            item { PendingCard(pending, vm) }
        }
        item { QuickAdd(c, frequent, spendRequest, onSpendHandled, vm, onAdded) }
        item { PoolCard(s, c) }
        item { RateRow(c, vm) }
        item {
            Text(
                "На этой неделе",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
            )
        }
        if (weekItems.isEmpty()) {
            item { Text("Пока ни одной траты. Так держать!", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp)) }
        }
        items(weekItems, key = { it.id }) { e -> ExpenseRow(e, c, showDay = true, onDelete = onDelete) }
    }
}

@Composable
private fun HeroCard(s: BudgetSummary, c: BudgetConfig) {
    val left = s.weekLeft
    val color = when {
        left < 0 -> AliColors.Bad
        left < s.weekLimit * 0.2 -> AliColors.Warn
        else -> AliColors.Good
    }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Осталось на неделю до ${s.weekEnd.format(shortFmt)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                BudgetMath.kztSigned(left),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = color,
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                if (left > 0) "≈ ${BudgetMath.kzt(s.perDayWeek)} в день · дней: ${s.daysLeftInWeek} · ${BudgetMath.rm(left, c.rate)}"
                else "Лимит недели превышен. Дальше берём из месячных денег.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { (s.weekSpent / (s.weekLimit + s.weekIncome).coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Потрачено ${BudgetMath.kzt(s.weekSpent)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("из ${BudgetMath.kzt(s.weekLimit)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (s.weekIncome > 0) {
                Text(
                    "Пополнения за неделю: +${BudgetMath.kzt(s.weekIncome)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AliColors.Good,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (s.todaySpent > 0) {
                Text(
                    "Сегодня: ${BudgetMath.kzt(s.todaySpent)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickAdd(
    c: BudgetConfig,
    frequent: List<Expense>,
    spendRequest: Int,
    onSpendHandled: () -> Unit,
    vm: BudgetViewModel,
    onAdded: (Expense) -> Unit
) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable(c.inputCurrency) { mutableStateOf(c.inputCurrency) }
    var category by rememberSaveable { mutableStateOf(Category.SHOP.key) }
    var note by rememberSaveable { mutableStateOf("") }
    var income by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val amount = BudgetMath.parseAmount(amountText)

    LaunchedEffect(spendRequest) {
        if (spendRequest > 0) {
            income = BudgetRequests.income
            runCatching { focus.requestFocus() }
            onSpendHandled()
        }
    }

    fun submit() {
        val a = amount ?: return
        vm.add(a, currency, Category.of(category), note, income, onAdded)
        amountText = ""
        note = ""
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !income, onClick = { income = false }, label = { Text("Трата") },
                    modifier = Modifier.height(40.dp))
                FilterChip(selected = income, onClick = { income = true }, label = { Text("Пополнение") },
                    modifier = Modifier.height(40.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { v -> amountText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10) },
                    placeholder = { Text("0") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.weight(1f).focusRequester(focus)
                )
                CurrencySwitch(currency) { currency = it }
            }
            if (amount != null) {
                Text(
                    if (currency == "MYR") "${trim(amount)} RM = ${BudgetMath.kzt(amount * c.rate)}"
                    else "≈ ${BudgetMath.rm(amount, c.rate)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            // Категории переносятся на новую строку, подписи не обрезаются
            if (!income) androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Category.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat.key,
                        onClick = { category = cat.key },
                        label = { Text(cat.label) }, leadingIcon = { Icon(cat.icon, null, Modifier.size(18.dp)) }
                    )
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(60) },
                placeholder = { Text(if (income) "Откуда (необязательно)" else "Что купил (необязательно)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { submit() },
                enabled = amount != null,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text(if (income) "Добавить пополнение" else "Добавить трату", fontWeight = FontWeight.SemiBold)
            }
            if (frequent.isNotEmpty() && !income) {
                Text("Частые, в одно касание:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    frequent.forEach { f ->
                        OutlinedButton(onClick = { vm.repeat(f, onAdded) }) {
                            Text(
                                "${f.note.take(18)} · ${originalText(f)}",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencySwitch(current: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(14.dp))
            .padding(3.dp)
    ) {
        listOf("MYR" to "RM", "KZT" to "₸").forEach { (code, label) ->
            val on = current == code
            Box(
                Modifier
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(11.dp))
                    .clickable { onChange(code) }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    label,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PoolCard(s: BudgetSummary, c: BudgetConfig) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Деньги на месяц", style = MaterialTheme.typography.titleMedium)
                Text(
                    BudgetMath.kztSigned(s.poolLeft),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (s.poolLeft < 0) AliColors.Bad else MaterialTheme.colorScheme.secondary
                )
            }
            LinearProgressIndicator(
                progress = { (s.poolSpent / s.poolAmount).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = if (s.poolLeft < 0) AliColors.Bad else MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
            Text(
                "Потрачено ${BudgetMath.kzt(s.poolSpent)} из ${BudgetMath.kzt(s.poolAmount)} (с ${c.poolStart.format(shortFmt)})" +
                    (if (s.poolIncome > 0) " · пополнения +${BudgetMath.kzt(s.poolIncome)}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (s.poolLeft > 0) {
                Text(
                    "До ${s.poolEnd.format(shortFmt)}: ${BudgetMath.kzt(s.perDayPool)} в день, ${BudgetMath.kzt(s.perWeekPool)} в неделю",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (s.perWeekPool < s.weekLimit) {
                    Text(
                        "Чтобы дотянуть, держись около ${BudgetMath.kzt(s.perWeekPool)} в неделю вместо ${BudgetMath.kzt(s.weekLimit)}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AliColors.Warn
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpenseRow(e: Expense, c: BudgetConfig, showDay: Boolean, onDelete: (Expense) -> Unit, onClick: (() -> Unit)? = null) {
    val cat = Category.of(e.category)
    val icon = if (e.isIncome) Icons.Filled.Add else cat.icon
    val tint = if (e.isIncome) AliColors.Good else Color(cat.color)
    val label = if (e.isIncome) "Пополнение" else cat.label
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).background(tint.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(20.dp), tint = tint) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.note.ifBlank { label }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            val sub = buildList {
                add(label)
                if (showDay) add(LocalDate.ofEpochDay(e.epochDay).format(DateTimeFormatter.ofPattern("EE, d MMM", ru)))
                if (e.originalCurrency == "MYR") add(originalText(e))
                if (e.source == "bank") add("выписка")
                if (e.source == "jarvis") add("через Jarvis")
                if (e.source == "auto") add("из уведомления")
            }
            Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(
            (if (e.isIncome) "+" else "−") + BudgetMath.kzt(e.amountKzt),
            fontWeight = FontWeight.SemiBold,
            color = if (e.isIncome) AliColors.Good else MaterialTheme.colorScheme.onSurface
        )
        IconButton(onClick = { onDelete(e) }) {
            Icon(Icons.Filled.Close, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun trim(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

private fun originalText(e: Expense): String =
    if (e.originalCurrency == "MYR") "${trim(e.originalAmount)} RM" else BudgetMath.kzt(e.originalAmount)

// ---------------------------------------------------------------- История

@Composable
private fun HistoryScreen(expenses: List<Expense>, c: BudgetConfig, onDelete: (Expense) -> Unit, onUpdate: (Expense) -> Unit) {
    var editing by remember { mutableStateOf<Expense?>(null) }
    val byDay = expenses.groupBy { it.epochDay }.toSortedMap(Comparator.reverseOrder())
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (expenses.isEmpty()) item { Text("Пока пусто", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        byDay.forEach { (day, list) ->
            item(key = "d$day") {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp, end = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        LocalDate.ofEpochDay(day).format(dayFmt).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(BudgetMath.kzt(list.filter { !it.isIncome }.sumOf { it.amountKzt }), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(list, key = { it.id }) { e -> ExpenseRow(e, c, showDay = false, onDelete = onDelete, onClick = { editing = e }) }
        }
    }
    editing?.let { e -> EditExpenseDialog(e, c, onDismiss = { editing = null }, onSave = { onUpdate(it); editing = null }) }
}

@Composable
private fun EditExpenseDialog(e: Expense, c: BudgetConfig, onDismiss: () -> Unit, onSave: (Expense) -> Unit) {
    var amountText by remember { mutableStateOf(trim(e.originalAmount)) }
    var currency by remember { mutableStateOf(e.originalCurrency) }
    var category by remember { mutableStateOf(e.category) }
    var note by remember { mutableStateOf(e.note) }
    var dateText by remember { mutableStateOf(LocalDate.ofEpochDay(e.epochDay).format(inputFmt)) }
    val amount = BudgetMath.parseAmount(amountText)
    val date = runCatching { LocalDate.parse(dateText.trim(), inputFmt) }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (e.isIncome) "Изменить пополнение" else "Изменить трату") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        singleLine = true,
                        label = { Text("Сумма") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    CurrencySwitch(currency) { currency = it }
                }
                OutlinedTextField(value = note, onValueChange = { note = it.take(60) }, singleLine = true, label = { Text("Что купил") })
                OutlinedTextField(value = dateText, onValueChange = { dateText = it }, singleLine = true, label = { Text("Дата (ДД.ММ.ГГГГ)") }, isError = date == null)
                if (!e.isIncome) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Category.entries.forEach { cat ->
                        FilterChip(selected = category == cat.key, onClick = { category = cat.key }, label = { Text(cat.label) }, leadingIcon = { Icon(cat.icon, null, Modifier.size(18.dp)) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount != null && date != null,
                onClick = {
                    val a = amount ?: return@TextButton
                    val kzt = if (currency == "MYR") a * c.rate else a
                    onSave(
                        e.copy(
                            amountKzt = Math.round(kzt * 100) / 100.0,
                            originalAmount = a,
                            originalCurrency = currency,
                            category = category,
                            note = note.trim(),
                            epochDay = (date ?: LocalDate.ofEpochDay(e.epochDay)).toEpochDay()
                        )
                    )
                }
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

// ---------------------------------------------------------------- Аналитика

@Composable
private fun AnalyticsScreen(s: BudgetSummary) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { CategoryCard("Эта неделя", s.byCategoryWeek) }
        item { CategoryCard("Весь месяц (с начала денег)", s.byCategoryPool) }
        item { WeeksCard(s) }
    }
}

@Composable
private fun CategoryCard(title: String, rows: List<Pair<Category, Double>>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(BudgetMath.kzt(rows.sumOf { it.second }), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (rows.isEmpty()) Text("Трат нет", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val max = rows.maxOfOrNull { it.second } ?: 1.0
            val total = rows.sumOf { it.second }.coerceAtLeast(1.0)
            rows.forEach { (cat, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.width(118.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(cat.icon, null, Modifier.size(16.dp), tint = Color(cat.color))
                        Text(" ${cat.label}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                    Box(Modifier.weight(1f).height(10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))) {
                        Box(
                            Modifier.fillMaxHeight().fillMaxWidth((v / max).toFloat().coerceIn(0.02f, 1f))
                                .background(Color(cat.color), RoundedCornerShape(6.dp))
                        )
                    }
                    Text(
                        "${BudgetMath.kzt(v)} · ${Math.round(v / total * 100)}%",
                        modifier = Modifier.width(110.dp).padding(start = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeksCard(s: BudgetSummary) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("По неделям (лимит ${BudgetMath.kzt(s.weekLimit)})", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            val max = maxOf(s.weekLimit, s.weeks.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                s.weeks.forEach { (start, v) ->
                    val over = v > s.weekLimit
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        if (v > 0) Text("${Math.round(v / 1000)}k", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight((v / max).toFloat().coerceIn(0.02f, 0.85f))
                                .background(if (over) AliColors.Bad else MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        )
                        Text(start.format(DateTimeFormatter.ofPattern("d.MM")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Настройки

@Composable
private fun BudgetSettingsScreen(c: BudgetConfig, vm: BudgetViewModel, message: (String, (() -> Unit)?) -> Unit) {
    var weekly by remember(c) { mutableStateOf(trim(c.weeklyLimit)) }
    var pool by remember(c) { mutableStateOf(trim(c.poolAmount)) }
    var rate by remember(c) { mutableStateOf(trim(c.rate)) }
    var start by remember(c) { mutableStateOf(c.poolStart.format(inputFmt)) }
    var end by remember(c) { mutableStateOf(c.poolEnd.format(inputFmt)) }
    var cur by remember(c) { mutableStateOf(c.inputCurrency) }
    var showNewMoney by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    val startD = runCatching { LocalDate.parse(start.trim(), inputFmt) }.getOrNull()
    val endD = runCatching { LocalDate.parse(end.trim(), inputFmt) }.getOrNull()

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AutoTrackCard(vm) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Лимиты", style = MaterialTheme.typography.titleMedium)
                    NumField("Лимит на неделю, ₸ (пн–вс)", weekly) { weekly = it }
                    NumField("Деньги на месяц, ₸", pool) { pool = it }
                    OutlinedTextField(start, { start = it }, label = { Text("Начало месяца (ДД.ММ.ГГГГ)") }, singleLine = true, isError = startD == null, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(end, { end = it }, label = { Text("Конец месяца (ДД.ММ.ГГГГ)") }, singleLine = true, isError = endD == null, modifier = Modifier.fillMaxWidth())
                    NumField("Курс: 1 RM = ₸", rate) { rate = it }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Вводить траты в", modifier = Modifier.weight(1f))
                        CurrencySwitch(cur) { cur = it }
                    }
                    Button(
                        onClick = {
                            val w = BudgetMath.parseAmount(weekly)
                            val p = BudgetMath.parseAmount(pool)
                            val r = BudgetMath.parseAmount(rate)
                            if (w == null || p == null || r == null || startD == null || endD == null || endD < startD) {
                                message("Проверь числа и даты", null)
                            } else {
                                vm.saveConfig(c.copy(weeklyLimit = w, poolAmount = p, rate = r, poolStart = startD, poolEnd = endD, inputCurrency = cur))
                                message("Сохранено", null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Сохранить") }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Пришли новые деньги", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Начнёт новый «месяц» с сегодняшнего дня. Старые траты останутся в истории.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { showNewMoney = true }, modifier = Modifier.fillMaxWidth()) { Text("Начать новый месяц") }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Перенести из веб-трекера", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Если записывал траты в старом трекере по ссылке: там «Настройки → Скопировать копию данных», потом вставь сюда. Траты из выписки за 5–9 декабря уже внесены.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        importText,
                        { importText = it },
                        placeholder = { Text("Вставь скопированные данные") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        enabled = importText.isNotBlank(),
                        onClick = { vm.importWeb(importText) { msg -> message(msg, null); importText = "" } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Перенести") }
                }
            }
        }
    }

    if (showNewMoney) {
        var amt by remember { mutableStateOf("100000") }
        var days by remember { mutableStateOf("31") }
        AlertDialog(
            onDismissRequest = { showNewMoney = false },
            title = { Text("Новый месяц") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumField("Сколько пришло, ₸", amt) { amt = it }
                    NumField("На сколько дней", days) { days = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val a = BudgetMath.parseAmount(amt)
                    val d = days.toLongOrNull()?.coerceIn(1, 120)
                    if (a != null && d != null) {
                        vm.newPool(a, d)
                        message("Новый месяц начался: ${BudgetMath.kzt(a)}", null)
                    }
                    showNewMoney = false
                }) { Text("Начать") }
            },
            dismissButton = { TextButton(onClick = { showNewMoney = false }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}

// ---------------------------------------------------------------- Автоучёт

/** Траты из уведомлений, которые ждут «Записать» / «Не трата». */
@Composable
private fun PendingCard(list: List<PendingTx>, vm: BudgetViewModel) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Ждут подтверждения", style = MaterialTheme.typography.titleMedium)
            list.forEach { p ->
                val money = if (p.currency == "MYR") "${trim(p.amount)} RM" else BudgetMath.kzt(p.amount)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (p.isIncome) "+" else "−") + money,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (p.isIncome) AliColors.Good else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            p.merchant.ifBlank { if (p.isIncome) "Пополнение" else "Трата" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { vm.dismissPending(p) }) { Text(if (p.isIncome) "Нет" else "Не трата") }
                    Button(onClick = { vm.confirmPending(p) }) { Text("Записать") }
                }
            }
        }
    }
}

@Composable
private fun AutoTrackCard(vm: BudgetViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mode by vm.autoMode.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val enabled = remember(tick) { com.example.study.outlook.OutlookNotificationListener.isNotificationAccessEnabled(context) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Автоучёт из Kaspi и Wallet", style = MaterialTheme.typography.titleMedium)
            Text(
                "Orbit читает уведомления Kaspi, Google Wallet, Samsung Pay, Maybank и Touch 'n Go и сам находит траты и пополнения. " +
                    "Всё остаётся на телефоне, сохраняются только сумма и название магазина.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (enabled) {
                Text("Доступ к уведомлениям включён", color = AliColors.Good, style = MaterialTheme.typography.bodyMedium)
            } else {
                OutlinedButton(
                    onClick = { com.example.study.outlook.OutlookNotificationListener.openNotificationAccessSettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Включить доступ к уведомлениям") }
                Text("В списке найди «Orbit: уведомления» и включи.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == "ask", onClick = { vm.setAutoMode("ask") }, label = { Text("Спрашивать") })
                FilterChip(selected = mode == "auto", onClick = { vm.setAutoMode("auto") }, label = { Text("Записывать автоматически") })
            }
        }
    }
}

/** Что открыть по кнопке виджета: трату или пополнение. */
object BudgetRequests {
    @Volatile var income: Boolean = false
}


/** Курс RM ↔ ₸ прямо на экране недели: видно, когда обновляли, и можно поменять. */
@Composable
private fun RateRow(c: BudgetConfig, vm: BudgetViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val updated = remember(c.rate) { BudgetSettings(context).rateUpdated }
    val dateText = if (updated <= 0L) "не обновлялся" else "обновлён " +
        java.time.LocalDate.ofEpochDay(updated).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag("ru-RU")))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Курс: 1 RM = ${"%.1f".format(java.util.Locale.US, c.rate).removeSuffix(".0")}\u00A0₸ · $dateText",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        androidx.compose.material3.TextButton(onClick = { editing = true }) { Text("Изменить") }
    }
    if (editing) {
        var text by remember { mutableStateOf("%.2f".format(java.util.Locale.US, c.rate).trimEnd('0').trimEnd('.')) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Курс ринггита") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("1 RM = ? ₸") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 10.0..1000.0 }?.let { vm.saveConfig(c.copy(rate = it)) }
                    editing = false
                }) { Text("Сохранить") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editing = false }) { Text("Отмена") } }
        )
    }
}
