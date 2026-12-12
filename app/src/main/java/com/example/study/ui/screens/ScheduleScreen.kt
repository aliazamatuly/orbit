package com.example.study.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.example.study.ui.components.Pill
import com.example.study.ui.components.SectionHeader
import com.example.study.ui.components.courseColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.study.data.local.ScheduleItemEntity
import com.example.study.data.local.WeekParity
import com.example.study.util.DateTimeFormatters

@Composable
fun ScheduleScreen(
    items: List<ScheduleItemEntity>,
    activeWeekParity: WeekParity,
    onSaveScheduleItem: (
        existing: ScheduleItemEntity?,
        title: String,
        courseName: String,
        dayOfWeek: Int,
        startMinutes: Int,
        endMinutes: Int,
        weekParity: WeekParity?,
        location: String
    ) -> Unit,
    onDeleteScheduleItem: (ScheduleItemEntity) -> Unit,
    onOpenImageImport: () -> Unit,
    editingItem: ScheduleItemEntity?,
    onDismissEditor: () -> Unit,
    onOpenEditor: (ScheduleItemEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedDay by remember { mutableIntStateOf(DateTimeFormatters.currentIsoDayOfWeek()) }

    val dayItems = remember(items, selectedDay) {
        items.filter { it.dayOfWeek == selectedDay }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Pill("Неделя: ${activeWeekParity.labelRu.lowercase()}", MaterialTheme.colorScheme.primary)
                OutlinedButton(onClick = onOpenImageImport) {
                    Text("Импорт по фото")
                }
            }
        }
        item {
            val today = DateTimeFormatters.currentIsoDayOfWeek()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in 1..7) {
                    val selected = selectedDay == d
                    val count = items.count { it.dayOfWeek == d }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surface
                            )
                            .clickable { selectedDay = d }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                    ) {
                        Text(
                            DateTimeFormatters.dayNameRu(d).take(2),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (count == 0) "–" else "$count",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { SectionHeader(DateTimeFormatters.dayNameRu(selectedDay), dayItems.size) }

        if (dayItems.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Расписание пустое или на этот день занятий нет.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenImageImport) {
                            Text("Импорт расписания по скриншоту")
                        }
                    }
                }
            }
        } else {
            items(dayItems, key = { it.id }) { item ->
                ScheduleCard(
                    item = item,
                    onEdit = { onOpenEditor(item) },
                    onDelete = { onDeleteScheduleItem(item) }
                )
            }
        }
    }

    if (editingItem != null) {
        ScheduleEditorDialog(
            initial = editingItem,
            defaultDay = selectedDay,
            onDismiss = onDismissEditor,
            onConfirm = { title, course, day, startMin, endMin, parity, location ->
                val target = if (editingItem.id == 0L) null else editingItem
                onSaveScheduleItem(target, title, course, day, startMin, endMin, parity, location)
                onDismissEditor()
            }
        )
    }
}

@Composable
private fun ScheduleCard(
    item: ScheduleItemEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = courseColor(item.courseName)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Pill(
                    "${DateTimeFormatters.formatMinutes(item.startMinutes)}–${DateTimeFormatters.formatMinutes(item.endMinutes)}",
                    accent
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.courseCode.ifBlank { "" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(text = item.title, style = MaterialTheme.typography.titleMedium)
            if (item.weekParity != null || item.weeks.isNotBlank()) {
                val pText = item.weekParity?.labelRu ?: "Каждая"
                val wText = if (item.weeks.isNotBlank()) " · Недели: ${item.weeks}" else ""
                Text(
                    text = "Неделя: $pText$wText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.location.isNotBlank() || item.teacher.isNotBlank()) {
                Text(
                    text = listOfNotNull(
                        item.location.takeIf { it.isNotBlank() }?.let { "Ауд: $it" },
                        item.teacher.takeIf { it.isNotBlank() }?.let { "Преп: $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onEdit) { Text("Изменить") }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onDelete) { Text("Удалить") }
            }
        }
    }
}

@Composable
private fun ScheduleEditorDialog(
    initial: ScheduleItemEntity,
    defaultDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        courseName: String,
        dayOfWeek: Int,
        startMinutes: Int,
        endMinutes: Int,
        weekParity: WeekParity?,
        location: String
    ) -> Unit
) {
    var title by remember { mutableStateOf(if (initial.id == 0L) "" else initial.title) }
    var courseName by remember { mutableStateOf(if (initial.id == 0L) "" else initial.courseName) }
    var dayOfWeek by remember { mutableIntStateOf(if (initial.id == 0L) defaultDay else initial.dayOfWeek) }
    var startHourText by remember { mutableStateOf((initial.startMinutes / 60).toString()) }
    var startMinText by remember { mutableStateOf((initial.startMinutes % 60).toString().padStart(2, '0')) }
    var endHourText by remember { mutableStateOf((initial.endMinutes / 60).toString()) }
    var endMinText by remember { mutableStateOf((initial.endMinutes % 60).toString().padStart(2, '0')) }
    var weekParity by remember { mutableStateOf(initial.weekParity) }
    var location by remember { mutableStateOf(initial.location) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Новое занятие" else "Изменить занятие") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Название занятия") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = courseName,
                        onValueChange = { courseName = it },
                        label = { Text("Предмет") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Text("День недели", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (d in 1..4) {
                            FilterChip(
                                selected = dayOfWeek == d,
                                onClick = { dayOfWeek = d },
                                label = { Text(DateTimeFormatters.dayNameRu(d).take(2)) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (d in 5..7) {
                            FilterChip(
                                selected = dayOfWeek == d,
                                onClick = { dayOfWeek = d },
                                label = { Text(DateTimeFormatters.dayNameRu(d).take(2)) }
                            )
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startHourText,
                            onValueChange = { startHourText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Нач. ч") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = startMinText,
                            onValueChange = { startMinText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Нач. м") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endHourText,
                            onValueChange = { endHourText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Кон. ч") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endMinText,
                            onValueChange = { endMinText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Кон. м") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Text("Чётность недели (необязательно)", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = weekParity == null,
                            onClick = { weekParity = null },
                            label = { Text("Не задано") }
                        )
                        WeekParity.entries.forEach { p ->
                            FilterChip(
                                selected = weekParity == p,
                                onClick = { weekParity = p },
                                label = { Text(p.labelRu) }
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Аудитория / место") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val startMin = (startHourText.toIntOrNull() ?: 9) * 60 + (startMinText.toIntOrNull() ?: 0)
                    val endMin = (endHourText.toIntOrNull() ?: 10) * 60 + (endMinText.toIntOrNull() ?: 30)
                    onConfirm(title, courseName, dayOfWeek, startMin, endMin, weekParity, location)
                }
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
