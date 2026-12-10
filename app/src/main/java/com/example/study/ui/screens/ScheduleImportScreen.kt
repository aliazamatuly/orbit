package com.example.study.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.study.data.local.WeekParity
import com.example.study.schedule.DraftScheduleSlot
import com.example.study.util.DateTimeFormatters

@Composable
fun ScheduleImportScreen(
    base64Preview: String?,
    drafts: List<DraftScheduleSlot>,
    isAnalyzing: Boolean,
    errorMessage: String,
    onImageSelected: (Uri) -> Unit,
    onAnalyzeImage: () -> Unit,
    onUpdateDraft: (DraftScheduleSlot) -> Unit,
    onRemoveDraft: (Int) -> Unit,
    onApplyDrafts: (replaceAll: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var editingSlot by remember { mutableStateOf<DraftScheduleSlot?>(null) }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onImageSelected(uri)
    }

    val pickGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onImageSelected(uri)
    }

    val previewBitmap = remember(base64Preview) {
        if (base64Preview.isNullOrBlank()) null
        else runCatching {
            val bytes = Base64.decode(base64Preview, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onBack) { Text("Назад") }
                Button(
                    onClick = {
                        pickMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Text("Выбрать скриншот")
                }
                OutlinedButton(onClick = { pickGalleryLauncher.launch("image/*") }) {
                    Text("Из галереи")
                }
            }
        }

        if (previewBitmap != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Предпросмотр расписания",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                        Button(
                            onClick = onAnalyzeImage,
                            enabled = !isAnalyzing
                        ) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                            }
                            Text("Распознать через Gemini")
                        }
                    }
                }
            }
        }

        if (errorMessage.isNotBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                    )
                ) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (drafts.isNotEmpty()) {
            item {
                Text(
                    text = "Распознано пар: ${drafts.size}. Проверьте и при необходимости измените перед сохранением.",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onApplyDrafts(false) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Добавить к существующему")
                    }
                    OutlinedButton(
                        onClick = { onApplyDrafts(true) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Заменить всё расписание")
                    }
                }
            }

            items(drafts, key = { it.tempId }) { slot ->
                val bg = if (slot.uncertain) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surface
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = bg)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${DateTimeFormatters.dayNameRu(slot.dayOfWeek)} · ${slot.startTime}–${slot.endTime} · ${slot.weekParity?.labelRu ?: "Каждая неделя"}" +
                                if (slot.uncertain) " · ПРОВЕРИТЬ" else "",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (slot.uncertain) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${slot.courseCode} ${slot.courseName}".trim(),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (slot.room.isNotBlank() || slot.teacher.isNotBlank() || slot.weeks.isNotBlank()) {
                            Text(
                                text = listOfNotNull(
                                    slot.room.takeIf { it.isNotBlank() }?.let { "Ауд: $it" },
                                    slot.teacher.takeIf { it.isNotBlank() }?.let { "Преп: $it" },
                                    slot.weeks.takeIf { it.isNotBlank() }?.let { "Нед: $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editingSlot = slot }) { Text("Изменить") }
                            TextButton(onClick = { onRemoveDraft(slot.tempId) }) { Text("Удалить") }
                        }
                    }
                }
            }
        }
    }

    val currentEdit = editingSlot
    if (currentEdit != null) {
        DraftSlotEditorDialog(
            slot = currentEdit,
            onDismiss = { editingSlot = null },
            onSave = { updated ->
                onUpdateDraft(updated.copy(uncertain = false))
                editingSlot = null
            }
        )
    }
}

@Composable
private fun DraftSlotEditorDialog(
    slot: DraftScheduleSlot,
    onDismiss: () -> Unit,
    onSave: (DraftScheduleSlot) -> Unit
) {
    var courseCode by remember { mutableStateOf(slot.courseCode) }
    var courseName by remember { mutableStateOf(slot.courseName) }
    var teacher by remember { mutableStateOf(slot.teacher) }
    var room by remember { mutableStateOf(slot.room) }
    var dayOfWeek by remember { mutableIntStateOf(slot.dayOfWeek) }
    var startTime by remember { mutableStateOf(slot.startTime) }
    var endTime by remember { mutableStateOf(slot.endTime) }
    var weeks by remember { mutableStateOf(slot.weeks) }
    var parity by remember { mutableStateOf<WeekParity?>(slot.weekParity) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Редактировать пару") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(
                        value = courseCode,
                        onValueChange = { courseCode = it },
                        label = { Text("Код предмета") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = courseName,
                        onValueChange = { courseName = it },
                        label = { Text("Название предмета") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startTime,
                            onValueChange = { startTime = it },
                            label = { Text("Начало HH:mm") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endTime,
                            onValueChange = { endTime = it },
                            label = { Text("Конец HH:mm") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Text("День недели (1=Пн..7=Вс)", style = MaterialTheme.typography.labelMedium)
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
                            value = room,
                            onValueChange = { room = it },
                            label = { Text("Аудитория") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = weeks,
                            onValueChange = { weeks = it },
                            label = { Text("Недели") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        value = teacher,
                        onValueChange = { teacher = it },
                        label = { Text("Преподаватель") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = parity == null,
                            onClick = { parity = null },
                            label = { Text("Каждая") }
                        )
                        WeekParity.entries.forEach { p ->
                            FilterChip(
                                selected = parity == p,
                                onClick = { parity = p },
                                label = { Text(p.labelRu) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        slot.copy(
                            courseCode = courseCode.trim(),
                            courseName = courseName.trim(),
                            teacher = teacher.trim(),
                            room = room.trim(),
                            dayOfWeek = dayOfWeek,
                            startTime = startTime.trim(),
                            endTime = endTime.trim(),
                            weeks = weeks.trim(),
                            weekParity = parity
                        )
                    )
                }
            ) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
