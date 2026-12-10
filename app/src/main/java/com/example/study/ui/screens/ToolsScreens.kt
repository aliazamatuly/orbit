package com.example.study.ui.screens

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.study.data.FocusState
import com.example.study.data.local.FocusSessionEntity
import com.example.study.data.local.GradeItemEntity
import com.example.study.ui.ExamSummaryState
import com.example.study.ui.components.EmptyState
import com.example.study.ui.components.Pill
import com.example.study.ui.components.SectionHeader
import com.example.study.ui.components.courseColor
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

// =====================================================================
// 🍅 Помидор
// =====================================================================

@Composable
fun FocusScreen(
    focus: FocusState,
    sessions: List<FocusSessionEntity>,
    courseOptions: List<String>,
    onStart: (course: String, focusMin: Int, breakMin: Int) -> Unit,
    onBreak: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    var course by remember { mutableStateOf(focus.courseName.ifBlank { courseOptions.firstOrNull().orEmpty() }) }
    var preset by remember { mutableIntStateOf(if (focus.focusMinutes == 50) 1 else 0) }
    val presets = listOf(25 to 5, 50 to 10)

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(focus.phase, focus.endAtEpochMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val active = focus.phase != FocusState.IDLE
    val remainingMs = (focus.endAtEpochMs - now).coerceAtLeast(0)
    val totalMs = (if (focus.phase == FocusState.BREAK) focus.breakMinutes else focus.focusMinutes) * 60_000L
    val finished = active && remainingMs == 0L
    val accent = if (focus.phase == FocusState.BREAK) Color(0xFF4FD1C5) else Color(0xFFFF6B6B)

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val weekAgo = today.minusDays(6)
    fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val todayMin = sessions.filter { dayOf(it.startedAtEpochMs) == today }.sumOf { it.minutes }
    val weekByCourse = sessions.filter { !dayOf(it.startedAtEpochMs).isBefore(weekAgo) }
        .groupBy { it.courseName }
        .mapValues { (_, v) -> v.sumOf { it.minutes } }
        .toList()
        .sortedByDescending { it.second }
    val weekMax = weekByCourse.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        when {
                            finished && focus.phase == FocusState.FOCUS -> "Готово! Время отдохнуть"
                            finished -> "Перерыв окончен"
                            focus.phase == FocusState.FOCUS -> "Фокус: ${focus.courseName}"
                            focus.phase == FocusState.BREAK -> "Перерыв"
                            else -> "Помидор"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp)) {
                        CircularProgressIndicator(
                            progress = { if (!active || totalMs == 0L) 0f else 1f - remainingMs.toFloat() / totalMs },
                            modifier = Modifier.fillMaxSize(),
                            strokeWidth = 12.dp,
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        val shownMs = if (active) remainingMs else presets[preset].first * 60_000L
                        Text(
                            String.format(Locale.ROOT, "%02d:%02d", shownMs / 60_000, (shownMs / 1000) % 60),
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (!active) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEachIndexed { i, (f, b) ->
                                FilterChip(selected = preset == i, onClick = { preset = i }, label = { Text("$f / $b мин") })
                            }
                        }
                        Button(
                            onClick = { onStart(course, presets[preset].first, presets[preset].second) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White)
                        ) { Text("Начать фокус") }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (finished && focus.phase == FocusState.FOCUS) {
                                Button(onClick = onBreak, modifier = Modifier.weight(1f)) { Text("Перерыв ${focus.breakMinutes} мин") }
                            }
                            if (finished && focus.phase == FocusState.BREAK) {
                                Button(
                                    onClick = { onStart(focus.courseName, focus.focusMinutes, focus.breakMinutes) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Ещё помидор") }
                            }
                            OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
                                Text(if (finished) "Закончить" else "Стоп")
                            }
                        }
                    }
                }
            }
        }

        if (focus.phase == FocusState.IDLE) {
            item {
                Text("Над чем работаешь?", style = MaterialTheme.typography.labelLarge)
                if (courseOptions.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        items(courseOptions) { c ->
                            FilterChip(selected = course == c, onClick = { course = c }, label = { Text(c) })
                        }
                    }
                }
                OutlinedTextField(
                    value = course,
                    onValueChange = { course = it },
                    label = { Text("Предмет или задача") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item { SectionHeader("Сегодня: $todayMin мин фокуса") }
        item { SectionHeader("За 7 дней по предметам") }
        if (weekByCourse.isEmpty()) {
            item {
                Text(
                    "Пока пусто. Закончи первый помидор, и здесь появится статистика.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(weekByCourse, key = { it.first }) { (c, minutes) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(c, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${minutes / 60} ч ${minutes % 60} мин", style = MaterialTheme.typography.bodySmall)
                    }
                    LinearProgressIndicator(
                        progress = { minutes.toFloat() / weekMax },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(50)),
                        color = courseColor(c),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }
    }
}

// =====================================================================
// 📊 Калькулятор оценок
// =====================================================================

@Composable
fun GradesScreen(
    items: List<GradeItemEntity>,
    courseOptions: List<String>,
    onSave: (GradeItemEntity) -> Unit,
    onDelete: (GradeItemEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val allCourses = (items.map { it.courseName } + courseOptions).distinct().sorted()
    var course by remember { mutableStateOf(allCourses.firstOrNull().orEmpty()) }
    var editing by remember { mutableStateOf<GradeItemEntity?>(null) }
    var target by remember { mutableDoubleStateOf(80.0) }

    val courseItems = items.filter { it.courseName == course }
    val graded = courseItems.filter { it.scorePercent != null }
    val earned = graded.sumOf { it.weightPercent * (it.scorePercent ?: 0.0) / 100.0 }
    val gradedWeight = graded.sumOf { it.weightPercent }
    val remainingWeight = courseItems.filter { it.scorePercent == null }.sumOf { it.weightPercent }
    val totalWeight = gradedWeight + remainingWeight
    val currentAvg = if (gradedWeight > 0) earned / gradedWeight * 100.0 else null
    val needed = if (remainingWeight > 0) (target - earned) / remainingWeight * 100.0 else null

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Добавь части оценки из outline (квизы, мидтерм, проект, файнал) с весом в %. Вводи баллы, когда их получишь, и я посчитаю, сколько нужно набрать на остальном.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(allCourses) { c ->
                    FilterChip(selected = course == c, onClick = { course = c }, label = { Text(c) })
                }
            }
            OutlinedTextField(
                value = course,
                onValueChange = { course = it },
                label = { Text("Предмет") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }

        if (course.isNotBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Цель по предмету", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(50.0, 60.0, 70.0, 80.0, 85.0, 90.0)) { t ->
                                FilterChip(selected = target == t, onClick = { target = t }, label = { Text("${t.toInt()}%") })
                            }
                        }
                        Text(
                            "Набрано: ${fmt(earned)} из ${fmt(gradedWeight)} возможных" +
                                (currentAvg?.let { " (средний ${fmt(it)}%)" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = when {
                                courseItems.isEmpty() -> "Добавь хотя бы одну часть оценки ниже."
                                needed == null -> "Все части оценены. Итог: ${fmt(earned)}%" + if (totalWeight < 99.9) " (сумма весов ${fmt(totalWeight)}%, проверь outline)" else ""
                                needed <= 0 -> "Цель ${target.toInt()}% уже набрана!"
                                needed > 100 -> "Даже 100% на оставшемся даст максимум ${fmt(earned + remainingWeight)}%. Цель ${target.toInt()}% недостижима."
                                else -> "Чтобы выйти на ${target.toInt()}%, нужно в среднем ${fmt(needed)}% на оставшихся ${fmt(remainingWeight)}% оценки."
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            items(courseItems, key = { it.id }) { g ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    onClick = { editing = g }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.titleSmall)
                            Text("вес ${fmt(g.weightPercent)}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill(
                            g.scorePercent?.let { "${fmt(it)}%" } ?: "нет балла",
                            if (g.scorePercent == null) MaterialTheme.colorScheme.onSurfaceVariant else courseColor(course)
                        )
                    }
                }
            }
            item {
                Button(
                    onClick = { editing = GradeItemEntity(courseName = course, name = "", weightPercent = 0.0) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("+ Часть оценки") }
            }
        } else {
            item {
                EmptyState(
                    icon = Icons.Filled.Calculate,
                    title = "Выбери или впиши предмет",
                    subtitle = "Например AIT201"
                )
            }
        }
    }

    val e = editing
    if (e != null) {
        var name by remember(e) { mutableStateOf(e.name) }
        var weight by remember(e) { mutableStateOf(if (e.weightPercent == 0.0) "" else fmt(e.weightPercent)) }
        var score by remember(e) { mutableStateOf(e.scorePercent?.let { fmt(it) } ?: "") }
        var maxPoints by remember(e) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (e.id == 0L) "Новая часть оценки" else "Изменить") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название (Midterm, Quiz 1…)") }, singleLine = true)
                    OutlinedTextField(
                        value = weight, onValueChange = { weight = it }, label = { Text("Вес в итоговой оценке, %") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    OutlinedTextField(
                        value = score, onValueChange = { score = it }, label = { Text("Твой балл (пусто — ещё не сдавал)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    OutlinedTextField(
                        value = maxPoints, onValueChange = { maxPoints = it }, label = { Text("Из скольки баллов (пусто = из 100)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val w = weight.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val raw = score.replace(',', '.').toDoubleOrNull()
                    val max = maxPoints.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
                    val pct = raw?.let { if (max != null) it / max * 100.0 else it }
                    onSave(e.copy(name = name, weightPercent = w, scorePercent = pct))
                    editing = null
                }) { Text("Сохранить") }
            },
            dismissButton = {
                Row {
                    if (e.id != 0L) {
                        TextButton(onClick = {
                            onDelete(e)
                            editing = null
                        }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { editing = null }) { Text("Отмена") }
                }
            }
        )
    }
}

private fun fmt(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.ROOT, "%.1f", v)

// =====================================================================
// 🎯 Сводка к экзамену
// =====================================================================

@Composable
fun ExamPrepScreen(
    state: ExamSummaryState,
    courseOptions: List<String>,
    onSelectCourse: (String) -> Unit,
    onGenerate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (state.courseName.isBlank() && courseOptions.isNotEmpty()) onSelectCourse(courseOptions.first())
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Gemini соберёт конспекты всех записанных лекций, дедлайны, даты экзаменов и твои оценки по предмету и скажет, что учить и в каком порядке.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(courseOptions) { c ->
                    FilterChip(selected = state.courseName == c, onClick = { onSelectCourse(c) }, label = { Text(c) })
                }
            }
        }
        if (state.courseName.isNotBlank()) {
            item {
                Button(
                    onClick = onGenerate,
                    enabled = !state.loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Gemini думает… (до 2 мин)")
                    } else {
                        Text(if (state.text.isBlank()) "Собрать сводку по ${state.courseName}" else "Обновить сводку")
                    }
                }
            }
        }
        if (state.error.isNotBlank()) {
            item {
                Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (state.text.isNotBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    SelectionContainer {
                        Text(state.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                    }
                }
            }
            item {
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Подготовка к экзамену: ${state.courseName}")
                        putExtra(Intent.EXTRA_TEXT, state.text)
                    }
                    context.startActivity(Intent.createChooser(send, "Отправить сводку"))
                }) { Text("Поделиться") }
            }
        }
    }
}
