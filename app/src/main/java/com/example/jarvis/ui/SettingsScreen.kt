package com.example.jarvis.ui

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import android.Manifest
import kotlinx.coroutines.launch
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.jarvis.alarm.BarcodeScanActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.Exact
import com.example.jarvis.study.StudyBridge

@Composable
fun SettingsScreen(vm: JarvisViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }

    // Перечитываем статусы, когда пользователь возвращается из системных настроек
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { JarvisCard(settings, vm) }
        item { VoiceCard(settings, vm) }
        item { QuietCard(settings, vm) }
        item { PhoneSetupCard(context, tick) }
        item { AlarmSettingsCard(settings, vm) }
        item { SmsCard(settings, tick) }
        item { MemoryCard(vm) }
        item { com.example.ali.todo.WhatToDoSettingsCard() }
        item { com.example.ali.digest.DigestSettingsCard() }
        item { BackupCard() }
        item {
            SectionCard("Обо мне") {
                var name by remember { mutableStateOf(settings.userName) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; settings.userName = it },
                    label = { Text("Как к тебе обращаться") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                var focus by remember { mutableIntStateOf(settings.focusMinutes) }
                Stepper("Учебный блок", focus, " мин") { focus = it.coerceIn(5, 90); settings.focusMinutes = focus }
            }
        }
        item {
            SectionCard("Приватность") {
                Text(
                    "Все данные хранятся только на телефоне. В интернет уходит только разговор с Jarvis: " +
                        "твоя фраза и короткая сводка (пары, дедлайны, напоминания, последние тренировки" +
                        (if (settings.shareNotes) " и последние заметки" else "") + ") отправляются в Google Gemini. " +
                        "Для дайджеста уходят только темы новостей. Будильник, напоминания и зал работают без интернета.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun MemoryCard(vm: JarvisViewModel) {
    val facts by vm.memory.collectAsState()
    SectionCard("Что Jarvis помнит") {
        if (facts.isEmpty()) {
            Text(
                "Пока ничего. Скажи или напиши «Запомни, что …», и Jarvis будет это учитывать.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        facts.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.forget(f) }) { Text("Забыть") }
            }
        }
    }
}

@Composable
private fun BackupCard() {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var last by remember { mutableStateOf(com.example.ali.backup.AliBackup.lastBackupMs(context)) }
    var busy by remember { mutableStateOf(false) }
    SectionCard("Резервные копии") {
        val whenText = if (last == 0L) "ещё не было" else
            java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMMM, HH:mm", java.util.Locale.forLanguageTag("ru-RU")))
        Text("Последняя копия: $whenText", style = MaterialTheme.typography.bodyMedium)
        Text(
            "Каждый день сохраняю учёбу, Jarvis, еду и бюджет (без ключей) в Android/data/com.example.ali/files/backups. Храню 7 последних дней.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { com.example.ali.backup.AliBackup.run(context) }.isSuccess
                }
                busy = false
                last = com.example.ali.backup.AliBackup.lastBackupMs(context)
                Toast.makeText(context, if (ok) "Копия сохранена" else "Не получилось сохранить копию", Toast.LENGTH_SHORT).show()
            }
        }) { Text(if (busy) "Сохраняю…" else "Сделать сейчас") }
    }
}

@Composable
private fun StatusRow(ok: Boolean, title: String, hint: String, button: String?, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title + if (ok) " — готово" else " — не настроено", style = MaterialTheme.typography.titleSmall, color = if (ok) MaterialTheme.colorScheme.onSurface else com.example.ali.ui.AliColors.Warn)
            if (!ok) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!ok && button != null) TextButton(onClick = onClick) { Text(button) }
    }
}

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
private fun PhoneSetupCard(context: Context, tick: Int) {
    val pkg = context.packageName
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // tick меняется при возврате из системных настроек: статусы пересчитываются
    val notifOk = remember(tick) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val exactOk = remember(tick) { Exact.canExact(context) }
    val fullScreenOk = remember(tick) {
        if (Build.VERSION.SDK_INT >= 34) {
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        } else true
    }
    val batteryOk = remember(tick) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg)
    }
    val study = remember(tick) { StudyBridge.status(context) }

    SectionCard("Настройка телефона") {
        Text("Чтобы будильник и напоминания срабатывали всегда, всё здесь должно быть с галочкой.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        StatusRow(notifOk, "Уведомления", "Без них Jarvis молчит.", "Включить") {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
        }
        StatusRow(exactOk, "Точные будильники", "Иначе напоминания опаздывают.", "Разрешить") {
            if (Build.VERSION.SDK_INT >= 31) open(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg")))
        }
        StatusRow(fullScreenOk, "Экран будильника поверх блокировки", "Иначе будет только уведомление.", "Разрешить") {
            if (Build.VERSION.SDK_INT >= 34) open(context, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$pkg")))
        }
        StatusRow(batteryOk, "Батарея без ограничений", "Samsung усыпляет приложения. Выбери «Не ограничено».", "Открыть") {
            open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")))
        }
        StatusRow(study == StudyBridge.Status.OK, "Связь со Study", study.text, null) {}
        TextButton(onClick = {
            open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        }) { Text("Все настройки приложения") }
    }
}

@Composable
private fun AlarmSettingsCard(s: AppSettings, vm: JarvisViewModel) {
    val context = LocalContext.current
    var math by remember { mutableIntStateOf(s.mathCount) }
    var ring by remember { mutableIntStateOf(s.ringMinutes) }
    var retry by remember { mutableIntStateOf(s.retryMinutes) }
    var checks by remember { mutableIntStateOf(s.requiredChecks) }
    var interval by remember { mutableIntStateOf(s.checkIntervalMinutes) }
    var window by remember { mutableIntStateOf(s.checkWindowSeconds) }

    var method by remember { mutableStateOf(s.alarmMethod) }
    var barcode by remember { mutableStateOf(s.wakeBarcode) }
    var ramp by remember { mutableStateOf(s.volumeRamp) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val code = r.contents
        if (!code.isNullOrBlank()) {
            barcode = code
            s.wakeBarcode = code
            method = "barcode"
            s.alarmMethod = "barcode"
            Toast.makeText(context, "Запомнил этот код. Теперь будильник выключается только им.", Toast.LENGTH_LONG).show()
        }
    }
    val stats = remember { com.example.jarvis.alarm.AlarmStats(context) }

    SectionCard("Будильник", accent = Amber, icon = Icons.Default.Alarm) {
        Text("Серия подъёмов с первого звонка: ${stats.streak} дн. (рекорд ${stats.best})",
            style = MaterialTheme.typography.bodySmall, color = Amber)
        Text("Как выключать", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = method == "math", onClick = { method = "math"; s.alarmMethod = "math" },
                label = { Text("Примеры") })
            FilterChip(selected = method == "barcode", onClick = {
                if (barcode.isBlank()) {
                    scan.launch(scanOptions("Наведи на штрихкод предмета в ванной"))
                } else {
                    method = "barcode"
                    s.alarmMethod = "barcode"
                }
            }, label = { Text("Штрихкод в ванной") })
        }
        if (method == "barcode") {
            Text(
                "Выбери предмет, который всегда лежит в ванной (зубная паста, шампунь), и отсканируй его штрихкод. " +
                    "Утром будильник замолчит, только когда ты дойдёшь до ванной и отсканируешь его. " +
                    "Если код потерялся, есть запасной путь: решить много примеров.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = { scan.launch(scanOptions("Наведи на штрихкод предмета в ванной")) }) {
                Text(if (barcode.isBlank()) "Запомнить штрихкод" else "Код сохранён. Заменить")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Громкость нарастает постепенно", Modifier.weight(1f))
            Switch(checked = ramp, onCheckedChange = { ramp = it; s.volumeRamp = it })
        }
        Stepper("Примеров, чтобы выключить", math) { math = it.coerceIn(1, 6); s.mathCount = math }
        Stepper("Звонит без ответа", ring, " мин") { ring = it.coerceIn(1, 10); s.ringMinutes = ring }
        Stepper("Потом снова через", retry, " мин") { retry = it.coerceIn(1, 30); s.retryMinutes = retry }
        Stepper("Проверок «ты не спишь?»", checks) { checks = it.coerceIn(0, 6); s.requiredChecks = checks }
        Stepper("Проверка каждые", interval, " мин") { interval = it.coerceIn(2, 30); s.checkIntervalMinutes = interval }
        Stepper("На ответ в проверке", window, " сек") { window = (it / 10 * 10).coerceIn(20, 300); s.checkWindowSeconds = window }
        Button(onClick = {
            vm.testAlarm()
            Toast.makeText(context, "Будильник зазвонит через 10 секунд. Можешь заблокировать экран.", Toast.LENGTH_LONG).show()
        }) { Text("Проверить будильник (через 10 сек)") }
    }
}

fun scanOptions(prompt: String): ScanOptions = ScanOptions()
    .setCaptureActivity(BarcodeScanActivity::class.java)
    .setPrompt(prompt)
    .setBeepEnabled(false)
    .setOrientationLocked(false)

@Composable
private fun JarvisCard(s: AppSettings, vm: JarvisViewModel) {
    val context = LocalContext.current
    val hasKey by vm.hasKey.collectAsState()
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(s.geminiModel) }
    var shareNotes by remember { mutableStateOf(s.shareNotes) }
    var conversation by remember { mutableStateOf(s.conversationMode) }
    var rate by remember { mutableFloatStateOf(s.speechRate) }
    var pitch by remember { mutableFloatStateOf(s.speechPitch) }
    var voiceName by remember { mutableStateOf(s.voiceName) }
    var voices by remember { mutableStateOf(emptyList<String>()) }
    var showVoices by remember { mutableStateOf(false) }

    SectionCard("Jarvis", icon = Icons.Default.GraphicEq) {
        Text(
            if (hasKey) "Ключ Gemini сохранён (зашифрован)." else "Чтобы Jarvis отвечал, нужен бесплатный ключ Gemini: " +
                "aistudio.google.com/apikey → Create API key. Можно взять тот же ключ, что в Study.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            value = key, onValueChange = { key = it },
            label = { Text(if (hasKey) "Новый ключ (если нужно заменить)" else "Ключ Gemini API") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(enabled = key.isNotBlank(), onClick = {
            vm.saveGeminiKey(key)
            key = ""
            Toast.makeText(context, "Ключ сохранён", Toast.LENGTH_SHORT).show()
        }) { Text("Сохранить ключ") }
        OutlinedTextField(
            value = model, onValueChange = { model = it; s.geminiModel = it },
            label = { Text("Модель") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Режим разговора (после ответа снова слушает)", Modifier.weight(1f))
            Switch(checked = conversation, onCheckedChange = { conversation = it; s.conversationMode = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Показывать Jarvis мои заметки", Modifier.weight(1f))
            Switch(checked = shareNotes, onCheckedChange = { shareNotes = it; s.shareNotes = it })
        }

    }
}

@Composable
private fun VoiceCard(s: AppSettings, vm: JarvisViewModel) {
    val context = LocalContext.current
    var rate by remember { mutableFloatStateOf(s.speechRate) }
    var pitch by remember { mutableFloatStateOf(s.speechPitch) }
    var voiceName by remember { mutableStateOf(s.voiceName) }
    var mode by remember { mutableStateOf(s.voiceMode) }
    var gVoice by remember { mutableStateOf(s.geminiVoice) }
    var engine by remember { mutableStateOf(s.ttsEngine) }
    var voices by remember { mutableStateOf(emptyList<android.speech.tts.Voice>()) }
    var showVoices by remember { mutableStateOf(false) }
    val sample = "Добрый день, ${s.address}. Все системы в норме."
    var speakReplies by remember { mutableStateOf(s.speakReplies) }

    SectionCard("Голос Jarvis", icon = Icons.Default.GraphicEq) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Озвучивать ответы")
                Text("Только когда спрашиваешь голосом. На текст отвечает текстом.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = speakReplies, onCheckedChange = { speakReplies = it; s.speakReplies = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(selected = mode == "system", onClick = { mode = "system"; s.voiceMode = "system" },
                label = { Text("Голос телефона") })
            androidx.compose.material3.FilterChip(selected = mode == "gemini", onClick = { mode = "gemini"; s.voiceMode = "gemini" },
                label = { Text("Голос Gemini") })
        }
        if (mode == "gemini") {
            Text("Живой голос через интернет, нужен ключ Gemini. Если не ответит, скажет голосом телефона.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.example.jarvis.ai.GeminiVoice.VOICES.forEach { v ->
                    androidx.compose.material3.FilterChip(selected = gVoice == v, onClick = { gVoice = v; s.geminiVoice = v; vm.speaker.speak(sample, force = true) },
                        label = { Text(v) })
                }
            }
        } else {
            val engines = remember { vm.speaker.engines() }
            if (engines.size > 1) {
                Text("Синтезатор", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    engines.forEach { (pkg, label) ->
                        androidx.compose.material3.FilterChip(
                            selected = engine == pkg || (engine.isBlank() && pkg == vm.speaker.currentEngine()),
                            onClick = { engine = pkg; voiceName = ""; vm.speaker.switchEngine(pkg); showVoices = false },
                            label = { Text(label) })
                    }
                }
            }
            OutlinedButton(onClick = { voices = vm.speaker.russianVoices(); showVoices = !showVoices }) {
                Text(if (voiceName.isBlank()) "Выбрать голос" else "Голос: ${voiceName.takeLast(18)}")
            }
            if (showVoices) {
                if (voices.isEmpty()) {
                    Text("Русских голосов нет. Установи «Синтезатор речи Google» и скачай русский голос.", style = MaterialTheme.typography.bodySmall)
                }
                voices.forEach { v ->
                    val good = v.quality >= android.speech.tts.Voice.QUALITY_HIGH
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text((if (v.name == voiceName) "● " else "○ ") + v.name + (if (good) " · хороший" else "") + (if (v.isNetworkConnectionRequired) " · интернет" else ""),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { voiceName = v.name; s.voiceName = v.name; vm.speaker.previewVoice(v.name, sample) }) { Text("Выбрать") }
                    }
                }
            }
            Text("Скорость ${"%.2f".format(rate)}", style = MaterialTheme.typography.bodySmall)
            Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.6f..1.6f,
                onValueChangeFinished = { s.speechRate = rate; vm.speaker.applySettings() })
            Text("Тон ${"%.2f".format(pitch)} (меньше = ниже голос)", style = MaterialTheme.typography.bodySmall)
            Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.5f..1.5f,
                onValueChangeFinished = { s.speechPitch = pitch; vm.speaker.applySettings() })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.speaker.speak(sample, force = true) }) { Text("Прослушать") }
            OutlinedButton(onClick = {
                runCatching { context.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("market://details?id=com.google.android.tts")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
            }) { Text("Ещё голоса") }
        }
    }
}

@Composable
private fun QuietCard(s: AppSettings, vm: JarvisViewModel) {
    val quiet by vm.quiet.collectAsState()
    var inClass by remember { mutableStateOf(s.quietInClass) }
    var whenSilent by remember { mutableStateOf(s.quietWhenSilent) }
    var alarm by remember { mutableStateOf(s.alarmWhenSilent) }
    SectionCard("Тихий режим") {
        Text(if (quiet == null) "Сейчас Jarvis говорит вслух." else "Сейчас молчит: $quiet. Отвечает только текстом.",
            style = MaterialTheme.typography.bodyMedium)
        QuietChips(vm, quiet != null)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Молчать на парах (по расписанию)", Modifier.weight(1f))
            Switch(checked = inClass, onCheckedChange = { inClass = it; s.quietInClass = it; vm.refresh() })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Молчать, когда телефон на беззвучном или «Не беспокоить»", Modifier.weight(1f))
            Switch(checked = whenSilent, onCheckedChange = { whenSilent = it; s.quietWhenSilent = it; vm.refresh() })
        }
        Text("Будильник, если телефон на беззвучном", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(selected = alarm == "ring", onClick = { alarm = "ring"; s.alarmWhenSilent = "ring" }, label = { Text("Звонить") })
            androidx.compose.material3.FilterChip(selected = alarm == "vibrate", onClick = { alarm = "vibrate"; s.alarmWhenSilent = "vibrate" }, label = { Text("Только вибрация") })
        }
        Text("«Звонить» надёжнее: будильник прозвенит, даже если звук выключен, и ты не проспишь.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Кнопки «Не говорить вслух»: 1 ч, 2 ч, 4 ч, пока не выключу. */
@Composable
fun QuietChips(vm: JarvisViewModel, isQuiet: Boolean) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isQuiet) {
            androidx.compose.material3.AssistChip(onClick = { vm.setQuiet(0) }, label = { Text("Говорить снова") })
        }
        listOf(60 to "1 ч", 120 to "2 ч", 240 to "4 ч", -1 to "Пока не выключу").forEach { (m, l) ->
            androidx.compose.material3.AssistChip(onClick = { vm.setQuiet(m) }, label = { Text("Тихо: $l") })
        }
    }
}

@Composable
private fun SmsCard(s: AppSettings, tick: Int) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(s.smsEnabled) }
    var phone by remember { mutableStateOf(s.smsPhone) }
    var name by remember { mutableStateOf(s.smsContactName) }
    var text by remember { mutableStateOf(s.smsText) }
    var after by remember { mutableIntStateOf(s.smsAfterRounds) }

    val granted = remember(tick, enabled) {
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
    }

    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        enabled = ok
        s.smsEnabled = ok
        if (!ok) Toast.makeText(context, "Без разрешения на СМС подстраховка не работает.", Toast.LENGTH_LONG).show()
    }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
            null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                phone = c.getString(0).orEmpty(); s.smsPhone = phone
                name = c.getString(1).orEmpty(); s.smsContactName = name
            }
        }
    }

    SectionCard("Подстраховка: написать близкому") {
        Text(
            "Если ты $after раз подряд не выключишь будильник, Jarvis один раз за утро отправит СМС выбранному человеку. " +
                "СМС уходит с твоей SIM-карты по тарифу оператора. По умолчанию выключено.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Включить", Modifier.weight(1f))
            Switch(checked = enabled && granted, onCheckedChange = { on ->
                if (on && !granted) {
                    smsPermission.launch(Manifest.permission.SEND_SMS)
                } else {
                    enabled = on
                    s.smsEnabled = on
                }
            })
        }
        if (enabled) {
            OutlinedButton(onClick = {
                pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            }) { Text(if (name.isBlank()) "Выбрать контакт" else "Кому: $name") }
            OutlinedTextField(
                value = phone, onValueChange = { phone = it; s.smsPhone = it },
                label = { Text("Номер телефона") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = text, onValueChange = { text = it; s.smsText = it },
                label = { Text("Текст сообщения") },
                modifier = Modifier.fillMaxWidth()
            )
            Stepper("После пропущенных звонков", after) { after = it.coerceIn(1, 10); s.smsAfterRounds = after }
        }
    }
}
