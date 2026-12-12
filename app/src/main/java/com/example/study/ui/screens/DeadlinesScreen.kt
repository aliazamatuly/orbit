package com.example.study.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.TaskStatus
import com.example.study.data.local.TaskType
import com.example.study.domain.AutoImportanceClassifier
import com.example.study.ui.components.DateTimePickerField
import com.example.study.ui.components.DeadlineCard
import com.example.study.ui.components.EmptyState
import com.example.study.ui.components.SectionHeader
import com.example.study.ui.components.importanceColor
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun DeadlinesScreen(
    deadlines: List<DeadlineEntity>,
    nowEpochMs: Long,
    onSaveDeadline: (
        existing: DeadlineEntity?,
        title: String,
        courseName: String,
        dueAtEpochMs: Long,
        status: TaskStatus,
        importance: Int,
        taskType: TaskType,
        notes: String
    ) -> Unit,
    onToggleDone: (DeadlineEntity, Boolean) -> Unit,
    onDeleteDeadline: (DeadlineEntity) -> Unit,
    onOpenOutlineImport: () -> Unit,
    editingDeadline: DeadlineEntity?,
    onDismissEditor: () -> Unit,
    onOpenEditor: (DeadlineEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var courseFilter by remember { mutableStateOf<String?>(null) }
    val courses = remember(deadlines) { deadlines.map { it.courseName }.distinct().sorted() }
    val visible = remember(deadlines, courseFilter) {
        if (courseFilter == null) deadlines else deadlines.filter { it.courseName == courseFilter }
    }

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val endOfWeek = today.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()

    val active = visible.filter { it.status != TaskStatus.DONE }.sortedBy { it.dueAtEpochMs }
    val groups = listOf(
        "Просрочено" to active.filter { it.dueAtEpochMs < nowEpochMs },
        "Сегодня" to active.filter { it.dueAtEpochMs in nowEpochMs until endOfToday },
        "Ближайшие 7 дней" to active.filter { it.dueAtEpochMs in endOfToday until endOfWeek },
        "Позже" to active.filter { it.dueAtEpochMs >= endOfWeek },
        "Сделано" to visible.filter { it.status == TaskStatus.DONE }.sortedByDescending { it.dueAtEpochMs }
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Мидки и файналы из course outline",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Фото или PDF → Gemini найдёт все даты",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                    Button(onClick = onOpenOutlineImport) { Text("Импорт") }
                }
            }
        }

        if (courses.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = courseFilter == null, onClick = { courseFilter = null }, label = { Text("Все") })
                    }
                    items(courses) { c ->
                        FilterChip(
                            selected = courseFilter == c,
                            onClick = { courseFilter = if (courseFilter == c) null else c },
                            label = { Text(c) }
                        )
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.Inbox,
                    title = "Дедлайнов пока нет",
                    subtitle = "Нажми «+», импортируй outline или подключи Moodle в Настройках."
                )
            }
        }

        groups.forEach { (title, list) ->
            if (list.isNotEmpty()) {
                item(key = "h_$title") { SectionHeader(title, list.size) }
                items(list, key = { "d_${it.id}" }) { d ->
                    DeadlineCard(
                        deadline = d,
                        nowMs = nowEpochMs,
                        onToggleDone = { checked -> onToggleDone(d, checked) },
                        onClick = { onOpenEditor(d) }
                    )
                }
            }
        }
    }

    if (editingDeadline != null) {
        DeadlineEditorDialog(
            initial = editingDeadline,
            onDismiss = onDismissEditor,
            onDelete = if (editingDeadline.id == 0L) {
                null
            } else {
                fun() {
                    onDeleteDeadline(editingDeadline)
                    onDismissEditor()
                }
            },
            onConfirm = { title, course, dueMs, status, importance, type, notes ->
                val target = if (editingDeadline.id == 0L) null else editingDeadline
                onSaveDeadline(target, title, course, dueMs, status, importance, type, notes)
                onDismissEditor()
            }
        )
    }
}

@Composable
private fun DeadlineEditorDialog(
    initial: DeadlineEntity,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onConfirm: (
        title: String,
        courseName: String,
        dueAtEpochMs: Long,
        status: TaskStatus,
        importance: Int,
        taskType: TaskType,
        notes: String
    ) -> Unit
) {
    val isNew = initial.id == 0L
    val defaultDue = remember {
        LocalDate.now().plusDays(1).atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    var title by remember { mutableStateOf(initial.title) }
    var courseName by remember { mutableStateOf(initial.courseName) }
    var dueMs by remember { mutableLongStateOf(if (isNew) defaultDue else initial.dueAtEpochMs) }
    var status by remember { mutableStateOf(initial.status) }
    var importance by remember { mutableIntStateOf(initial.importance.coerceIn(1, 3)) }
    var taskType by remember { mutableStateOf(initial.taskType) }
    var notes by remember { mutableStateOf(initial.notes) }
    var touchedManually by remember { mutableStateOf(!isNew) }

    val autoSuggestion = remember(title, notes, dueMs) {
        AutoImportanceClassifier.classify(title = title, notes = notes, dueAtEpochMs = dueMs)
    }
    // Для нового дедлайна тип и важность подставляются автоматически, пока их не поменяли вручную
    val shownImportance = if (touchedManually) importance else autoSuggestion.importance
    val shownType = if (touchedManually) taskType else autoSuggestion.taskType

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Новый дедлайн" else "Дедлайн", fontWeight = FontWeight.SemiBold) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Название (например: Midterm AIT201)") },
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
                    Text("Срок", style = MaterialTheme.typography.labelMedium)
                    DateTimePickerField(epochMs = dueMs, onChange = { dueMs = it })
                }
                item {
                    Text("Тип", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TaskType.entries) { t ->
                            FilterChip(
                                selected = shownType == t,
                                onClick = {
                                    if (!touchedManually) importance = autoSuggestion.importance
                                    touchedManually = true
                                    taskType = t
                                },
                                label = { Text(t.labelRu) }
                            )
                        }
                    }
                }
                item {
                    Text("Важность", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "Низкая", 2 to "Средняя", 3 to "Высокая").forEach { (imp, label) ->
                            FilterChip(
                                selected = shownImportance == imp,
                                onClick = {
                                    if (!touchedManually) taskType = autoSuggestion.taskType
                                    touchedManually = true
                                    importance = imp
                                },
                                label = { Text(label, color = if (shownImportance == imp) importanceColor(imp) else MaterialTheme.colorScheme.onSurfaceVariant) }
                            )
                        }
                    }
                    if (!touchedManually && title.isNotBlank()) {
                        Text(
                            "Подобрано автоматически: ${autoSuggestion.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isNew) {
                    item {
                        Text("Статус", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TaskStatus.entries.forEach { st ->
                                FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.labelRu) })
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Заметки") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (onDelete != null) {
                    item {
                        TextButton(onClick = onDelete) {
                            Text("Удалить дедлайн", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = { onConfirm(title, courseName, dueMs, status, shownImportance, shownType, notes) }
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
