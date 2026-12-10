package com.example.jarvis.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.example.jarvis.core.Days
import com.example.jarvis.data.SetRow
import com.example.jarvis.data.WorkoutSetEntity
import com.example.jarvis.gym.ParsedSet
import com.example.jarvis.gym.WorkoutParser
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ru = Locale.forLanguageTag("ru-RU")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GymScreen(vm: JarvisViewModel, modifier: Modifier) {
    val exercises by vm.exercises.collectAsState()
    val recent by vm.recentSets.collectAsState()
    val selected by vm.selectedExercise.collectAsState()
    val exerciseSets by vm.exerciseSets.collectAsState()

    var text by rememberSaveable { mutableStateOf("") }
    var yesterday by rememberSaveable { mutableStateOf(false) }
    val parsed = remember(text) { WorkoutParser.parse(text) }
    val voice = rememberVoiceInput { heard -> text = if (text.isBlank()) heard else text + "\n" + heard }

    val days = recent.groupBy { it.epochDay }.toSortedMap(reverseOrder<Long>())

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard("Записать тренировку", accent = Mint, icon = Icons.Default.FitnessCenter) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("жим лёжа 60 на 8, 62.5 на 6\nприсед 80x5x3") },
                    minLines = 2,
                    trailingIcon = { MicButton(voice) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (parsed.isNotEmpty()) {
                    parsed.forEach { Text("✓ ${it.name}: ${WorkoutParser.formatSets(it.sets)}") }
                } else if (text.isNotBlank()) {
                    Text("Не понял. Формат: название, потом «вес на повторы». Каждое упражнение с новой строки.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = yesterday, onClick = { yesterday = !yesterday }, label = { Text("Это было вчера") })
                    Spacer(Modifier.weight(1f))
                    Button(enabled = parsed.isNotEmpty(), onClick = {
                        val day = LocalDate.now().minusDays(if (yesterday) 1 else 0).toEpochDay()
                        vm.saveWorkout(parsed, day)
                        text = ""
                        yesterday = false
                    }) { Text("Сохранить") }
                }
            }
        }

        item {
            SectionCard("Прогресс", icon = Icons.Default.ShowChart) {
                if (exercises.isEmpty()) {
                    Text("Запиши первую тренировку, и здесь появится график.")
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        exercises.forEach { e ->
                            FilterChip(selected = selected == e.id, onClick = { vm.selectExercise(e.id) }, label = { Text(e.name) })
                        }
                    }
                    if (selected != null) ProgressBlock(exerciseSets)
                }
            }
        }

        if (days.isNotEmpty()) {
            item {
                SectionCard("Дни тренировок за 2 месяца", accent = Amber, icon = Icons.Default.CalendarMonth) {
                    val counts = IntArray(7)
                    days.keys.forEach { d -> counts[LocalDate.ofEpochDay(d).dayOfWeek.value - 1]++ }
                    Text(Days.SHORT.mapIndexed { i, s -> "$s ${counts[i]}" }.joinToString("  ·  "))
                    Text("Всего тренировок: ${days.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        days.entries.take(14).forEach { (day, rows) ->
            item(key = "day$day") { DayCard(day, rows, vm) }
        }
    }
}

@Composable
private fun DayCard(day: Long, rows: List<SetRow>, vm: JarvisViewModel) {
    val date = LocalDate.ofEpochDay(day)
    val title = when (date) {
        LocalDate.now() -> "Сегодня"
        LocalDate.now().minusDays(1) -> "Вчера"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ru)).replaceFirstChar { it.uppercase() }
    }
    SectionCard(title) {
        rows.groupBy { it.exerciseId }.forEach { (exId, sets) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${sets.first().exerciseName}: ${WorkoutParser.formatSets(sets.map { ParsedSet(it.weightKg, it.reps) })}",
                    Modifier.weight(1f)
                )
                IconButton(onClick = { vm.deleteSets(day, exId) }) {
                    Icon(Icons.Default.Delete, "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ProgressBlock(sets: List<WorkoutSetEntity>) {
    var volume by rememberSaveable { mutableStateOf(false) }
    if (sets.isEmpty()) return
    val bodyweight = sets.all { it.weightKg == 0.0 }
    val byDay = sets.groupBy { it.epochDay }.toSortedMap()
    val points = byDay.values.map { l ->
        when {
            volume && bodyweight -> l.sumOf { it.reps }.toDouble()
            volume -> l.sumOf { it.weightKg * it.reps }
            bodyweight -> l.maxOf { it.reps }.toDouble()
            else -> l.maxOf { it.weightKg }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = !volume, onClick = { volume = false },
            label = { Text(if (bodyweight) "Макс. повторы" else "Макс. вес") })
        FilterChip(selected = volume, onClick = { volume = true }, label = { Text("Объём") })
    }
    if (points.size < 2) {
        Text("Нужно минимум 2 тренировки, чтобы нарисовать график.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        LineChart(points)
    }

    val last = byDay.values.last()
    Text("Последняя: ${WorkoutParser.formatSets(last.map { ParsedSet(it.weightKg, it.reps) })}")
    if (!bodyweight) {
        val best = sets.maxOf { WorkoutParser.estimated1Rm(it.weightKg, it.reps) }
        val firstMax = byDay.values.first().maxOf { it.weightKg }
        val lastMax = last.maxOf { it.weightKg }
        val diff = lastMax - firstMax
        Text("Оценка максимума на 1 раз: ${"%.1f".format(best)} кг")
        if (byDay.size > 1) {
            Text(
                "С первой записи: ${if (diff >= 0) "+" else ""}${WorkoutParser.formatWeight(diff).replace("свой вес", "0")} кг",
                color = if (diff > 0) Mint else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LineChart(points: List<Double>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val left = 70f
        val top = 20f
        val bottom = size.height - 20f
        val right = size.width - 16f
        val min = points.min()
        val max = points.max().let { if (it == min) min + 1 else it }
        fun x(i: Int) = left + (right - left) * i / (points.size - 1)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - min) / (max - min))).toFloat()

        for (k in 0..2) {
            val gy = top + (bottom - top) * k / 2f
            drawLine(grid, Offset(left, gy), Offset(right, gy), strokeWidth = 2f)
        }
        val paint = android.graphics.Paint().apply {
            color = label
            textSize = 30f
            isAntiAlias = true
        }
        drawContext.canvas.nativeCanvas.drawText(WorkoutParser.formatWeight(max).replace("свой вес", "0"), 0f, top + 10f, paint)
        drawContext.canvas.nativeCanvas.drawText(WorkoutParser.formatWeight(min).replace("свой вес", "0"), 0f, bottom, paint)

        val path = Path()
        points.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, line, style = Stroke(width = 5f))
        points.forEachIndexed { i, v -> drawCircle(line, radius = 8f, center = Offset(x(i), y(v))) }
    }
}
