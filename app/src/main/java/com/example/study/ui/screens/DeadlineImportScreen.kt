package com.example.study.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.study.data.local.TaskType
import com.example.study.deadlines.DraftDeadline
import com.example.study.deadlines.PreparedDocument
import com.example.study.ui.components.DatePickerButton
import com.example.study.ui.components.DateTimePickerField
import com.example.study.ui.components.Pill
import com.example.study.ui.components.courseColor
import com.example.study.ui.components.importanceColor
import com.example.study.util.DateTimeFormatters
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun DeadlineImportScreen(
    document: PreparedDocument?,
    drafts: List<DraftDeadline>,
    isAnalyzing: Boolean,
    errorMessage: String,
    courseHint: String,
    semesterStart: LocalDate?,
    onCourseHintChange: (String) -> Unit,
    onSemesterStartChange: (LocalDate) -> Unit,
    onFileSelected: (Uri) -> Unit,
    onAnalyze: () -> Unit,
    onUpdateDraft: (DraftDeadline) -> Unit,
    onRemoveDraft: (Int) -> Unit,
    onSaveDrafts: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editing by remember { mutableStateOf<DraftDeadline?>(null) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onFileSelected(uri)
    }

    val preview = remember(document) {
        if (document == null || !document.isImage) null
        else runCatching {
            val bytes = Base64.decode(document.base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val savable = drafts.count { it.dueAtEpochMs != null }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onBack) { Text("Назад") }
                Button(
                    onClick = { pickFile.launch(arrayOf("image/*", "application/pdf")) },
                    modifier = Modifier.weight(1f)
                ) { Text("Выбрать фото или PDF") }
            }
        }

        item {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Подсказки для Gemini (необязательно)", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = courseHint,
                        onValueChange = onCourseHintChange,
                        label = { Text("Предмет, если его нет на фото") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Понедельник 1-й недели семестра. Нужен, чтобы «Week 8» превратилась в дату.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DatePickerButton(
                        date = semesterStart,
                        placeholder = "Выбрать начало семестра",
                        onPicked = onSemesterStartChange,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (document != null) {
            item {
                Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (preview != null) {
                            Image(
                                bitmap = preview,
                                contentDescription = "Выбранный файл",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(document.displayName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Button(onClick = onAnalyze, enabled = !isAnalyzing, modifier = Modifier.fillMaxWidth()) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(8.dp))
                                Text("Gemini читает… (до 2 мин)")
                            } else {
                                Text("Найти дедлайны через Gemini")
                            }
                        }
                    }
                }
            }
        }

        if (errorMessage.isNotBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(14.dp))
                }
            }
        }

        if (drafts.isNotEmpty()) {
            item {
                Text(
                    "Найдено: ${drafts.size}. Проверь даты. Красным помечено то, где Gemini не уверен или нет даты.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            items(drafts, key = { it.tempId }) { d ->
                DraftCard(d, onEdit = { editing = d }, onRemove = { onRemoveDraft(d.tempId) })
            }
            item {
                Button(onClick = onSaveDrafts, enabled = savable > 0, modifier = Modifier.fillMaxWidth()) {
                    Text("Сохранить $savable в дедлайны")
                }
                if (savable < drafts.size) {
                    Text(
                        "Без даты не сохранятся: ${drafts.size - savable}. Нажми «Изменить» и выбери дату.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    val current = editing
    if (current != null) {
        DraftEditorDialog(
            draft = current,
            onDismiss = { editing = null },
            onSave = {
                onUpdateDraft(it.copy(uncertain = false))
                editing = null
            }
        )
    }
}

@Composable
private fun DraftCard(d: DraftDeadline, onEdit: () -> Unit, onRemove: () -> Unit) {
    val warn = d.uncertain || d.dueAtEpochMs == null
    Card(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.error.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(d.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (d.courseName.isNotBlank()) Pill(d.courseName, courseColor(d.courseName))
                if (d.weight.isNotBlank()) Pill(d.weight, importanceColor(d.importance))
            }
            Text(
                text = when {
                    d.dueAtEpochMs != null -> DateTimeFormatters.formatDateTime(d.dueAtEpochMs) +
                        (d.week?.let { " · неделя $it" } ?: "")
                    d.week != null -> "Неделя ${d.week}: укажи начало семестра или дату"
                    else -> "Дата не найдена"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (d.notes.isNotBlank()) {
                Text(d.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row {
                TextButton(onClick = onEdit) { Text("Изменить") }
                TextButton(onClick = onRemove) { Text("Убрать") }
            }
        }
    }
}

@Composable
private fun DraftEditorDialog(draft: DraftDeadline, onDismiss: () -> Unit, onSave: (DraftDeadline) -> Unit) {
    val fallbackDue = remember {
        LocalDate.now().plusDays(7).atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    var title by remember { mutableStateOf(draft.title) }
    var course by remember { mutableStateOf(draft.courseName) }
    var due by remember { mutableLongStateOf(draft.dueAtEpochMs ?: fallbackDue) }
    var type by remember { mutableStateOf(draft.taskType) }
    var importance by remember { mutableIntStateOf(draft.importance) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Проверь дедлайн") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                item {
                    OutlinedTextField(value = course, onValueChange = { course = it }, label = { Text("Предмет") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                item {
                    Text("Срок", style = MaterialTheme.typography.labelMedium)
                    DateTimePickerField(epochMs = due, onChange = { due = it })
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TaskType.entries) { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.labelRu) })
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "Низкая", 2 to "Средняя", 3 to "Высокая").forEach { (imp, label) ->
                            FilterChip(selected = importance == imp, onClick = { importance = imp }, label = { Text(label) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(draft.copy(title = title.trim(), courseName = course.trim(), dueAtEpochMs = due, taskType = type, importance = importance))
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
