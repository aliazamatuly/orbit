package com.example.study.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.study.data.local.LectureEntity
import com.example.study.lectures.RecordingState
import com.example.study.ui.components.EmptyState
import com.example.study.ui.components.Pill
import com.example.study.ui.components.SectionHeader
import com.example.study.ui.components.courseColor
import com.example.study.util.DateTimeFormatters
import kotlinx.coroutines.delay

private val RecordRed = Color(0xFFFF5A5F)

@Composable
fun LecturesScreen(
    lectures: List<LectureEntity>,
    recording: RecordingState,
    courseOptions: List<String>,
    suggestedCourse: String,
    onStart: (String) -> Unit,
    onStop: () -> Unit,
    onReprocess: (LectureEntity) -> Unit,
    onRename: (LectureEntity, String, String) -> Unit,
    onDelete: (LectureEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var openedId by remember { mutableStateOf<Long?>(null) }
    val opened = lectures.firstOrNull { it.id == openedId }

    if (opened != null) {
        BackHandler { openedId = null }
        LectureDetail(
            lecture = opened,
            onBack = { openedId = null },
            onReprocess = { onReprocess(opened) },
            onRename = { t, c -> onRename(opened, t, c) },
            onDelete = {
                onDelete(opened)
                openedId = null
            },
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            RecorderCard(
                recording = recording,
                courseOptions = courseOptions,
                suggestedCourse = suggestedCourse,
                onStart = onStart,
                onStop = onStop
            )
        }

        item { SectionHeader("Записанные лекции", lectures.size) }
        if (lectures.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.Mic,
                    title = "Пока нет записей",
                    subtitle = "Включи запись на паре. После остановки Gemini сделает расшифровку, конспект и список вероятных вопросов."
                )
            }
        } else {
            items(lectures, key = { it.id }) { l ->
                LectureCard(l, isCurrent = recording.isRecording && recording.startedAtEpochMs == l.recordedAtEpochMs) {
                    openedId = l.id
                }
            }
        }
    }
}

@Composable
private fun RecorderCard(
    recording: RecordingState,
    courseOptions: List<String>,
    suggestedCourse: String,
    onStart: (String) -> Unit,
    onStop: () -> Unit
) {
    val context = LocalContext.current
    var course by remember(suggestedCourse) { mutableStateOf(suggestedCourse) }
    var permissionDenied by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) onStart(course)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (recording.isRecording) RecordRed.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (recording.isRecording) {
                var elapsed by remember { mutableLongStateOf(0L) }
                LaunchedEffect(recording.startedAtEpochMs) {
                    while (true) {
                        elapsed = (System.currentTimeMillis() - recording.startedAtEpochMs) / 1000
                        delay(1000)
                    }
                }
                val pulse = rememberInfiniteTransition(label = "pulse")
                val a by pulse.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.25f,
                    animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
                    label = "dot"
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .alpha(a)
                            .clip(CircleShape)
                            .background(RecordRed)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Идёт запись", style = MaterialTheme.typography.titleMedium, color = RecordRed)
                }
                Text(formatDuration(elapsed), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (recording.courseName.isNotBlank()) Pill(recording.courseName, courseColor(recording.courseName))
                Text(
                    "Можно выключить экран и убрать телефон. Остановить можно и из уведомления.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RecordRed, contentColor = Color.White)
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Text("  Остановить и сделать конспект")
                }
            } else {
                Text("Записать лекцию", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Gemini расшифрует речь (рус/англ), сделает конспект и подскажет, что вероятно будет на экзамене.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (courseOptions.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(courseOptions) { c ->
                            FilterChip(selected = course == c, onClick = { course = c }, label = { Text(c) })
                        }
                    }
                }
                OutlinedTextField(
                    value = course,
                    onValueChange = { course = it },
                    label = { Text("Предмет") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) onStart(course) else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RecordRed, contentColor = Color.White)
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = null)
                    Text("  Начать запись")
                }
                if (permissionDenied) {
                    Text(
                        "Нет доступа к микрофону. Разреши его: Settings → Apps → Study → Permissions → Microphone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun LectureCard(l: LectureEntity, isCurrent: Boolean, onClick: () -> Unit) {
    val accent = courseColor(l.courseName)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(l.courseName, accent)
                StatusPill(l.status, isCurrent)
            }
            Text(l.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(
                "${DateTimeFormatters.formatDateTime(l.recordedAtEpochMs)} · ${formatDuration(l.durationSec)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (l.status == "DONE" && l.summary.isNotBlank()) {
                Text(
                    l.summary.lines().take(2).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun StatusPill(status: String, isCurrent: Boolean) {
    val (text, color) = when {
        isCurrent -> "● запись" to RecordRed
        status == "DONE" -> "готово" to Color(0xFF68D391)
        status == "PROCESSING" -> "Gemini работает…" to Color(0xFFF6AD55)
        status == "ERROR" -> "ошибка" to MaterialTheme.colorScheme.error
        else -> "ждёт обработки" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Pill(text, color)
}

@Composable
private fun LectureDetail(
    lecture: LectureEntity,
    onBack: () -> Unit,
    onReprocess: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    val tabs = listOf("Конспект", "К экзамену", "Расшифровка")
    val body = when (tab) {
        0 -> lecture.summary
        1 -> lecture.examFocus
        else -> lecture.transcript
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onBack) { Text("Назад") }
                OutlinedButton(onClick = { renaming = true }) { Text("Переименовать") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(lecture.courseName, courseColor(lecture.courseName))
                Text(lecture.title, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${DateTimeFormatters.formatDateTime(lecture.recordedAtEpochMs)} · ${formatDuration(lecture.durationSec)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (lecture.status) {
            "PROCESSING" -> item {
                InfoCard("Gemini слушает запись и пишет конспект. Обычно это 2–10 минут. Можно закрыть приложение, придёт уведомление.")
            }
            "ERROR" -> item {
                InfoCard("Не получилось: ${lecture.errorMessage}", isError = true) {
                    Button(onClick = onReprocess) { Text("Попробовать ещё раз") }
                }
            }
            "RECORDED", "RECORDING" -> item {
                InfoCard("Запись ещё не обработана.") {
                    Button(onClick = onReprocess) { Text("Сделать конспект через Gemini") }
                }
            }
        }

        if (lecture.status == "DONE") {
            item {
                TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                    tabs.forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    SelectionContainer {
                        Text(
                            body.ifBlank { "Пусто" },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val text = buildString {
                            append("${lecture.courseName} — ${lecture.title}\n")
                            append(DateTimeFormatters.formatDateTime(lecture.recordedAtEpochMs)).append("\n\n")
                            append("КОНСПЕКТ\n").append(lecture.summary).append("\n\n")
                            append("К ЭКЗАМЕНУ\n").append(lecture.examFocus).append("\n\n")
                            append("РАСШИФРОВКА\n").append(lecture.transcript)
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${lecture.courseName} — ${lecture.title}")
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(send, "Отправить конспект"))
                    }) { Text("Поделиться") }
                    OutlinedButton(onClick = onReprocess) { Text("Переделать") }
                }
            }
        }

        item {
            TextButton(onClick = { confirmDelete = true }) {
                Text("Удалить запись", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить лекцию?") },
            text = { Text("Удалятся аудио, расшифровка и конспект. Это нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } }
        )
    }

    if (renaming) {
        var t by remember { mutableStateOf(lecture.title) }
        var c by remember { mutableStateOf(lecture.courseName) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Название и предмет") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = t, onValueChange = { t = it }, label = { Text("Тема") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = c, onValueChange = { c = it }, label = { Text("Предмет") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(t, c)
                    renaming = false
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun InfoCard(text: String, isError: Boolean = false, action: (@Composable () -> Unit)? = null) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            action?.invoke()
        }
    }
}

private fun formatDuration(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
