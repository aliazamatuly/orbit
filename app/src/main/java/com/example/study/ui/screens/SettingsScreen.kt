package com.example.study.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.study.data.local.AppSettingsEntity
import com.example.study.data.local.WeekParity
import com.example.study.outlook.OutlookNotificationListener
import com.example.study.util.DateTimeFormatters
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettingsEntity,
    initialGeminiApiKey: String,
    isSyncing: Boolean,
    statusBanner: String,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectWeekParity: (WeekParity) -> Unit,
    onSaveIcalUrl: (String) -> Unit,
    onSyncIcalNow: () -> Unit,
    onSaveGeminiConfig: (apiKey: String, modelName: String) -> Unit,
    onOpenScheduleImport: () -> Unit,
    onExportBackupJson: suspend () -> String,
    onImportBackupJson: (String) -> Unit,
    onOpenMail: () -> Unit = {},
    pendingMailCount: Int = 0,
    onOpenTool: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var icalInput by remember(settings.icalUrl) { mutableStateOf(settings.icalUrl) }
    var geminiKeyInput by remember(initialGeminiApiKey) { mutableStateOf(initialGeminiApiKey) }
    var geminiModelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var localNotice by remember(statusBanner) { mutableStateOf(statusBanner) }

    LaunchedEffect(statusBanner) {
        if (statusBanner.isNotBlank()) localNotice = statusBanner
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = onExportBackupJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    localNotice = "Резервная копия сохранена в JSON"
                }.onFailure {
                    localNotice = "Ошибка сохранения файла: ${it.message}"
                }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.use { inp ->
                    inp.readBytes().toString(Charsets.UTF_8)
                } ?: ""
                onImportBackupJson(text)
            }.onFailure {
                localNotice = "Ошибка чтения файла: ${it.message}"
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (localNotice.isNotBlank()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = localNotice,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Инструменты", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { onOpenTool("exam") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Подготовка к экзамену")
                    }
                    OutlinedButton(onClick = { onOpenTool("grades") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Калькулятор оценок")
                    }
                    OutlinedButton(onClick = { onOpenTool("focus") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Фокус-таймер")
                    }
                }
            }
        }

        // Тёмная тема теперь общая для всего приложения ALI

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Текущая неделя семестра", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WeekParity.entries.forEach { p ->
                            FilterChip(
                                selected = settings.currentWeekParity == p,
                                onClick = { onSelectWeekParity(p) },
                                label = { Text(p.labelRu) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Расписание по скриншоту", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Распознавание сетки расписания через Gemini Flash с проверкой перед сохранением.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onOpenScheduleImport) {
                        Text("Импорт расписания")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Outlook (уведомления) и Gemini Flash", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = onOpenMail) {
                        Text(if (pendingMailCount > 0) "Письма Outlook ($pendingMailCount новых)" else "Письма Outlook")
                    }
                    OutlinedButton(
                        onClick = { OutlookNotificationListener.openNotificationAccessSettings(context) }
                    ) {
                        Text("Доступ к уведомлениям Android")
                    }
                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        label = { Text("Gemini API ключ (EncryptedSharedPreferences)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = geminiModelInput,
                        onValueChange = { geminiModelInput = it },
                        label = { Text("Модель Flash (например: gemini-flash-latest)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSaveGeminiConfig(geminiKeyInput, geminiModelInput) }
                    ) {
                        Text("Сохранить Gemini")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Импорт из Moodle (iCal URL)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Moodle -> Calendar -> Export -> Get calendar URL",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = icalInput,
                        onValueChange = { icalInput = it },
                        label = { Text("Ссылка календаря .ics / URL") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSaveIcalUrl(icalInput) }) {
                            Text("Сохранить URL")
                        }
                        Button(
                            onClick = {
                                onSaveIcalUrl(icalInput)
                                onSyncIcalNow()
                            },
                            enabled = !isSyncing
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.padding(end = 6.dp))
                            }
                            Text("Синхронизировать")
                        }
                    }
                    if (settings.lastIcalSyncEpochMs != null) {
                        Text(
                            text = "Последняя синхронизация: ${DateTimeFormatters.formatDateTime(settings.lastIcalSyncEpochMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (settings.lastSyncMessage.isNotBlank()) {
                        Text(text = settings.lastSyncMessage, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Резервная копия (JSON)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { createDocumentLauncher.launch("study_backup.json") }) {
                            Text("Экспорт JSON")
                        }
                        OutlinedButton(onClick = { openDocumentLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                            Text("Импорт JSON")
                        }
                    }
                }
            }
        }
    }
}
