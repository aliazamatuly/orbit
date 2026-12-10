package com.example.calories.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.calories.data.DayTotal
import com.example.calories.data.WeightEntry
import com.example.calories.domain.GoalCalculator
import com.example.calories.domain.WeeklyStats
import com.example.calories.ui.MainViewModel
import com.example.calories.ui.PlanStatus
import com.example.calories.ui.components.SectionCard
import com.example.calories.util.fmt1
import com.example.calories.util.shortDate
import com.example.calories.util.toNumberOrNull
import java.time.LocalDate
import kotlin.math.max

@Composable
fun ProgressScreen(vm: MainViewModel) {
    val weights by vm.weights.collectAsState()
    val totals by vm.dailyTotals.collectAsState()
    val goals by vm.goals.collectAsState()
    val profile by vm.profile.collectAsState()
    val focus = LocalFocusManager.current
    var input by remember { mutableStateOf("") }

    val today = LocalDate.now()
    val todayWeight = weights.lastOrNull()?.takeIf { it.day == today.toEpochDay() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Прогресс", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }

        // --- Итоги недели ---
        item {
            val weeklyAi by vm.weeklyAi.collectAsState()
            val weeklyStatus by vm.weeklyStatus.collectAsState()
            val stats = WeeklyStats.compute(totals, weights, today.toEpochDay(), goals)
            SectionCard {
                Text("Итоги недели", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(stats.summary(goals), style = MaterialTheme.typography.bodyMedium)
                weeklyAi?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                when (val st = weeklyStatus) {
                    PlanStatus.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Разбираю неделю…")
                    }
                    is PlanStatus.Failed -> {
                        Text(st.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        FilledTonalButton(onClick = { vm.reviewWeek() }) { Text("Повторить") }
                    }
                    PlanStatus.Idle -> FilledTonalButton(onClick = { vm.reviewWeek() }) {
                        Text(if (weeklyAi == null) "Разбор недели от ИИ" else "Обновить разбор")
                    }
                }
            }
        }

        // --- Вес ---
        item {
            SectionCard {
                Text("Вес", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val first = weights.firstOrNull()
                val last = weights.lastOrNull()
                if (last != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${last.kg.fmt1()} кг", style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.width(12.dp))
                        if (first != null && first.day != last.day) {
                            val diff = last.kg - first.kg
                            Text(
                                (if (diff <= 0) "−" else "+") + "${kotlin.math.abs(diff).fmt1()} кг с ${shortDate(LocalDate.ofEpochDay(first.day))}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (diff <= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                    val bmi = GoalCalculator.bmi(profile.heightCm, last.kg)
                    Text(
                        "ИМТ ${bmi.fmt1()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    weeklyPace(weights)?.let { pace ->
                        Text(
                            "Темп за последние недели: " + (if (pace <= 0) "−" else "+") + "${kotlin.math.abs(pace).fmt1()} кг/нед",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        "Взвешивайся раз в неделю, утром до еды, и записывай сюда.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { v -> input = v.filter { it.isDigit() || it == '.' || it == ',' } },
                        label = { Text(if (todayWeight != null) "Исправить вес за сегодня" else "Вес сегодня, кг") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    val kg = input.toNumberOrNull()
                    Button(
                        onClick = {
                            if (kg != null) {
                                vm.setWeight(kg)
                                input = ""
                                focus.clearFocus()
                            }
                        },
                        enabled = kg != null && kg in 30.0..300.0
                    ) { Text("Записать") }
                }
            }
        }

        if (weights.size >= 2) {
            item {
                SectionCard {
                    Text("График веса", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    WeightChart(weights.takeLast(26))
                }
            }
        }

        // --- Калории ---
        item {
            SectionCard {
                Text("Калории за 14 дней", style = MaterialTheme.typography.titleMedium)
                val last7 = (0L..6L).map { today.minusDays(it).toEpochDay() }
                val logged = totals.filter { it.day in last7 && it.kcal > 0 }
                if (logged.isNotEmpty()) {
                    Text(
                        "В среднем за неделю: ${logged.sumOf { it.kcal } / logged.size} ккал в день (дней с записями: ${logged.size})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                CaloriesChart(totals, goals.kcal, today)
            }
        }

        if (weights.isNotEmpty()) {
            item {
                SectionCard {
                    Text("Записи веса", style = MaterialTheme.typography.titleMedium)
                    weights.takeLast(10).reversed().forEach { w ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(shortDate(LocalDate.ofEpochDay(w.day)), modifier = Modifier.weight(1f))
                            Text("${w.kg.fmt1()} кг")
                            IconButton(onClick = { vm.deleteWeight(w.day) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Средняя скорость изменения веса за последние ~4 недели (кг/нед). */
private fun weeklyPace(weights: List<WeightEntry>): Double? {
    if (weights.size < 2) return null
    val last = weights.last()
    val start = weights.lastOrNull { last.day - it.day >= 21 } ?: weights.first()
    val days = last.day - start.day
    if (days < 6) return null
    return (last.kg - start.kg) / days * 7
}

@Composable
private fun WeightChart(points: List<WeightEntry>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val minKg = points.minOf { it.kg }
    val maxKg = points.maxOf { it.kg }
    val range = max(maxKg - minKg, 1.0)
    val firstDay = points.first().day
    val span = max(points.last().day - firstDay, 1L)

    Row {
        Column(
            Modifier
                .height(140.dp)
                .width(44.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(maxKg.fmt1(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(minKg.fmt1(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(
            Modifier
                .weight(1f)
                .height(140.dp)
        ) {
            val pad = 6.dp.toPx()
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            drawLine(grid, Offset(0f, pad), Offset(size.width, pad), 1.dp.toPx())
            drawLine(grid, Offset(0f, size.height - pad), Offset(size.width, size.height - pad), 1.dp.toPx())
            val path = Path()
            points.forEachIndexed { i, p ->
                val x = pad + w * ((p.day - firstDay).toFloat() / span)
                val y = pad + h * (1f - ((p.kg - minKg) / range).toFloat())
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            points.forEach { p ->
                val x = pad + w * ((p.day - firstDay).toFloat() / span)
                val y = pad + h * (1f - ((p.kg - minKg) / range).toFloat())
                drawCircle(line, radius = 4.dp.toPx(), center = Offset(x, y))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 44.dp)) {
        Text(shortDate(LocalDate.ofEpochDay(firstDay)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(shortDate(LocalDate.ofEpochDay(points.last().day)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CaloriesChart(totals: List<DayTotal>, goal: Int, today: LocalDate) {
    val days = (13 downTo 0).map { today.minusDays(it.toLong()) }
    val byDay = totals.associateBy { it.day }
    val values = days.map { byDay[it.toEpochDay()]?.kcal ?: 0 }
    val top = max(values.maxOrNull() ?: 0, goal).coerceAtLeast(1) * 1.1f
    val ok = MaterialTheme.colorScheme.primary
    val over = MaterialTheme.colorScheme.tertiary
    val goalColor = MaterialTheme.colorScheme.onSurfaceVariant
    val empty = MaterialTheme.colorScheme.surfaceVariant

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
    ) {
        val slot = size.width / days.size
        val barW = slot * 0.6f
        values.forEachIndexed { i, v ->
            val x = i * slot + (slot - barW) / 2
            if (v == 0) {
                drawRect(empty, Offset(x, size.height - 3.dp.toPx()), Size(barW, 3.dp.toPx()))
            } else {
                val h = size.height * (v / top)
                drawRect(if (v > goal) over else ok, Offset(x, size.height - h), Size(barW, h))
            }
        }
        val gy = size.height * (1f - goal / top)
        drawLine(
            goalColor, Offset(0f, gy), Offset(size.width, gy), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        )
    }
    Row(Modifier.fillMaxWidth()) {
        days.forEach { d ->
            Text(
                d.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        "Пунктир — цель $goal ккал. Оранжевые столбики — выше цели.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

