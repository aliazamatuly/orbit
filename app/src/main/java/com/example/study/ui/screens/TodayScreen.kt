package com.example.study.ui.screens

import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.School
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.ScheduleItemEntity
import com.example.study.ui.StudyUiState
import com.example.study.ui.components.DeadlineCard
import com.example.study.ui.components.EmptyState
import com.example.study.ui.components.Pill
import com.example.study.ui.components.SectionHeader
import com.example.study.ui.components.courseColor
import com.example.study.util.DateTimeFormatters
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TodayScreen(
    state: StudyUiState,
    onToggleDone: (DeadlineEntity, Boolean) -> Unit,
    onOpenDeadline: (DeadlineEntity) -> Unit,
    onOpenTool: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val now = state.nowEpochMs
    val nowLocal = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val nowMinutes = nowLocal.hour * 60 + nowLocal.minute
    val classes = state.todaySchedule.sortedBy { it.startMinutes }
    val doneToday = state.doneTodayDeadlines.size
    val activeTotal = state.urgentDeadlines.size + doneToday

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            HeroCard(
                greeting = greetingFor(nowLocal.hour),
                dateText = nowLocal.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru")))
                    .replaceFirstChar { it.uppercase() },
                weekText = "Неделя: ${state.activeWeekParity.labelRu.lowercase()}",
                overdue = state.overdueDeadlines.size,
                urgent = state.urgentDeadlines.size,
                upcoming = state.upcomingDeadlines.size,
                classesCount = classes.size,
                doneToday = doneToday,
                progress = if (activeTotal == 0) 0f else doneToday.toFloat() / activeTotal
            )
        }

        item {
            val focus = state.tools.focus
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ToolTile(
                    icon = Icons.Filled.Timer,
                    label = when (focus.phase) {
                        "FOCUS" -> "Фокус идёт"
                        "BREAK" -> "Перерыв"
                        else -> "Фокус"
                    },
                    highlighted = focus.phase != "IDLE",
                    onClick = { onOpenTool("focus") },
                    modifier = Modifier.weight(1f)
                )
                ToolTile(Icons.Filled.BarChart, "Оценки", false, { onOpenTool("grades") }, Modifier.weight(1f))
                ToolTile(Icons.Filled.School, "К экзамену", false, { onOpenTool("exam") }, Modifier.weight(1f))
            }
        }

        item { SectionHeader("Пары сегодня", classes.size) }
        if (classes.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.EventAvailable,
                    title = "Сегодня пар нет",
                    subtitle = "Можно спокойно заняться дедлайнами."
                )
            }
        } else {
            items(classes, key = { "sched_${it.id}" }) { item ->
                ClassRow(
                    item = item,
                    isNow = nowMinutes in item.startMinutes until item.endMinutes,
                    isPast = nowMinutes >= item.endMinutes
                )
            }
        }

        if (state.overdueDeadlines.isNotEmpty()) {
            item { SectionHeader("Просрочено", state.overdueDeadlines.size) }
            items(state.overdueDeadlines.take(10), key = { "over_${it.id}" }) { d ->
                DeadlineCard(d, now, onToggleDone = { onToggleDone(d, it) }, onClick = { onOpenDeadline(d) })
            }
        }

        item { SectionHeader("Ближайшие 48 часов", state.urgentDeadlines.size) }
        if (state.urgentDeadlines.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.CheckCircle,
                    title = "Ничего не горит",
                    subtitle = "В ближайшие 48 часов сроков нет."
                )
            }
        } else {
            items(state.urgentDeadlines, key = { "urg_${it.id}" }) { d ->
                DeadlineCard(d, now, onToggleDone = { onToggleDone(d, it) }, onClick = { onOpenDeadline(d) })
            }
        }

        if (state.upcomingDeadlines.isNotEmpty()) {
            item { SectionHeader("На очереди", state.upcomingDeadlines.size) }
            items(state.upcomingDeadlines.take(8), key = { "up_${it.id}" }) { d ->
                DeadlineCard(d, now, onToggleDone = { onToggleDone(d, it) }, onClick = { onOpenDeadline(d) })
            }
        }

        if (state.doneTodayDeadlines.isNotEmpty()) {
            item { SectionHeader("Сделано сегодня", state.doneTodayDeadlines.size) }
            items(state.doneTodayDeadlines, key = { "done_${it.id}" }) { d ->
                DeadlineCard(d, now, onToggleDone = { onToggleDone(d, it) })
            }
        }
    }
}

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Доброе утро"
    in 12..17 -> "Добрый день"
    in 18..22 -> "Добрый вечер"
    else -> "Доброй ночи"
}

@Composable
private fun HeroCard(
    greeting: String,
    dateText: String,
    weekText: String,
    overdue: Int,
    urgent: Int,
    upcoming: Int,
    classesCount: Int,
    doneToday: Int,
    progress: Float
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(greeting, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(
                    "$dateText · $weekText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBox("$overdue", "просрочено", Modifier.weight(1f), alert = overdue > 0)
                    StatBox("$urgent", "за 48 ч", Modifier.weight(1f))
                    StatBox("$upcoming", "впереди", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (doneToday == 0) "Сегодня ещё ничего не закрыто" else "Закрыто сегодня: $doneToday",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.9f)
                )
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }
    }
}

@Composable
private fun StatBox(value: String, label: String, modifier: Modifier = Modifier, alert: Boolean = false) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (alert) MaterialTheme.colorScheme.error.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.14f))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = if (alert) MaterialTheme.colorScheme.error else Color.White, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun ClassRow(item: ScheduleItemEntity, isNow: Boolean, isPast: Boolean) {
    val accent = courseColor(item.courseName)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isNow) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(56.dp)) {
                Text(
                    DateTimeFormatters.formatMinutes(item.startMinutes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    DateTimeFormatters.formatMinutes(item.endMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .width(4.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accent)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                val details = listOfNotNull(
                    item.courseCode.takeIf { it.isNotBlank() },
                    item.location.takeIf { it.isNotBlank() }?.let { "ауд. $it" },
                    item.teacher.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (details.isNotBlank()) {
                    Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (isNow) Pill("сейчас", accent)
        }
    }
}


@Composable
private fun ToolTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            androidx.compose.material3.Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
