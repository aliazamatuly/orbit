package com.example.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.ui.unit.sp
import com.example.jarvis.ai.JarvisBrain
import com.example.jarvis.alarm.AlarmStats
import com.example.jarvis.core.DayLog
import com.example.jarvis.core.Days
import com.example.jarvis.core.NextTime
import com.example.jarvis.data.ReminderType
import com.example.jarvis.data.kind
import java.time.LocalDate
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.core.AppSettings
import com.example.jarvis.data.FocusEntity
import com.example.jarvis.data.stepDone
import com.example.jarvis.data.stepList
import com.example.jarvis.reminders.ReminderScheduler

@Composable
fun TodayScreen(vm: JarvisViewModel, modifier: Modifier, goTo: (String) -> Unit, openSettings: () -> Unit) {
    val context = LocalContext.current
    val summary by vm.summary.collectAsState()
    val hub by vm.hub.collectAsState()
    val hasKey by vm.hasKey.collectAsState()
    val focus by vm.focus.collectAsState()
    val alarms by vm.alarms.collectAsState()
    val reminders by vm.reminders.collectAsState()
    val recent by vm.recentSets.collectAsState()
    val core by vm.coreState.collectAsState()
    val tick by vm.dayTick.collectAsState()
    val focusMinutes = remember { AppSettings(context).focusMinutes }
    val streak = remember(tick, summary) { AlarmStats(context).streak }

    // Пересчитываем каждую минуту, чтобы не висело прошедшее время
    val minute by androidx.compose.runtime.produceState(0) {
        while (true) { kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L); value++ }
    }
    val nextAlarm = remember(alarms, minute) {
        alarms.mapNotNull { a -> AlarmController.nextFor(a)?.let { a to it } }.minByOrNull { it.second }
    }
    val nextReminder = remember(reminders, minute) {
        reminders.mapNotNull { r -> ReminderScheduler.next(r)?.let { r to it } }.minByOrNull { it.second }
    }

    // Цели на сегодня для колец
    val today = LocalDate.now()
    val todayRem = reminders.filter { r ->
        r.enabled && (r.onceEpochDay == today.toEpochDay() || (r.onceEpochDay == null && Days.contains(r.daysMask, today.dayOfWeek)))
    }
    val waterTarget = todayRem.filter { it.kind == ReminderType.WATER }
        .sumOf { NextTime.occurrencesOfDay(it.startMinutes, it.intervalMinutes, it.endMinutes).size }
        .let { if (it == 0) 6 else it }
    val vitTarget = todayRem.count { it.kind == ReminderType.VITAMINS }.coerceAtLeast(1)
    val gymDay = todayRem.any { it.kind == ReminderType.GYM }
    val trainedToday = recent.any { it.epochDay == today.toEpochDay() }
    val log = remember(tick) { DayLog(context) }
    var digestOpen by rememberSaveable { mutableStateOf(false) }
    if (digestOpen) com.example.ali.digest.DigestFullScreen(onClose = { digestOpen = false })

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        summary?.dateText?.replaceFirstChar { it.uppercase() } ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        summary?.greeting ?: "Привет",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Быстрая запись одной строкой, без интернета
        item { com.example.ali.quick.QuickCaptureBar() }

        // Одно небольшое дело вместо ленты
        item { com.example.ali.todo.WhatToDoCard(goTo = goTo, openDigest = { digestOpen = true }) }

        // Ключ Gemini один раз на всё приложение
        if (!hasKey) {
            item { GeminiKeyCard(onSave = vm::saveGeminiKey) }
        }

        // Всё сразу: учёба, еда, бюджет из соседних вкладок
        hub?.let { h ->
            item { HubCard(h) }
        }

        // Короткие новости по интересам, раз в день
        item { com.example.ali.digest.DigestCard(openFull = { digestOpen = true }) }

        // Главная карточка: ядро Jarvis + будильник
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JarvisCore(core, 0f, size = 64.dp, onClick = {
                        goTo("jarvis")
                        vm.listenRequest.value = true
                    })
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Jarvis", style = MaterialTheme.typography.titleMedium)
                        Text("Нажми на круг, чтобы поговорить", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Alarm, null, Modifier.size(16.dp), tint = Amber)
                            Text(
                                " " + (nextAlarm?.let { AlarmController.describe(it.second) } ?: "будильник выключен"),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (streak >= 2) {
                            Text("Встаёшь с первого раза $streak дн. подряд", style = MaterialTheme.typography.bodySmall, color = Amber)
                        }
                        nextReminder?.let { (r, at) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(r.kind.icon(), null, Modifier.size(16.dp), tint = r.kind.color())
                                Text(" ${r.title} — ${AlarmController.describe(at)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (nextAlarm == null) {
                    OutlinedButton(onClick = { goTo("routine") }) { Text("Включить будильник") }
                }
            }
        }

        // Кольца дня
        item {
            SectionCard("Мой день", icon = Icons.Default.DonutLarge) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ProgressRing("Главное", if (focus?.done == true) 1 else 0, 1, Amber)
                    ProgressRing("Вода", log.count(ReminderType.WATER), waterTarget, ReminderType.WATER.color()) {
                        vm.markDone(ReminderType.WATER)
                    }
                    ProgressRing("Витамины", log.count(ReminderType.VITAMINS), vitTarget, ReminderType.VITAMINS.color()) {
                        vm.markDone(ReminderType.VITAMINS)
                    }
                    if (gymDay || trainedToday) {
                        ProgressRing("Зал", if (trainedToday) 1 else 0, 1, Mint) { goTo("gym") }
                    }
                }
                Text("Нажми на кольцо, чтобы отметить.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { FocusCard(focus, summary?.focusSuggestion, vm) }

        // Подробности дня свёрнуты: главные цифры уже есть в «Коротко»
        item {
            var open by rememberSaveable { mutableStateOf(false) }
            SectionCard {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { open = !open }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.School, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Подробно на день", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(if (open) "Свернуть" else "Открыть", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                val s = summary
                if (open) { if (s == null) Text("Собираю…") else SummaryContent(s, showMoneyAndFood = false) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        s?.let { vm.speak(JarvisBrain.morningLine(context) + it.speech()) }
                    }) {
                        Icon(Icons.Default.VolumeUp, null, Modifier.size(18.dp)); Text(" Вслух")
                    }
                    OutlinedButton(onClick = { vm.startFocusTimer("Учебный блок") }) {
                        Icon(Icons.Default.Timer, null, Modifier.size(18.dp)); Text(" $focusMinutes мин")
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusCard(f: FocusEntity?, suggestion: String?, vm: JarvisViewModel) {
    SectionCard("Главное на сегодня", accent = MaterialTheme.colorScheme.secondary, icon = Icons.Default.Flag) {
        if (f == null) {
            var text by rememberSaveable { mutableStateOf("") }
            Text("Одно дело. Только одно. Остальное потом.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                placeholder = { Text("Например: сделать введение к эссе") },
                modifier = Modifier.fillMaxWidth()
            )
            if (suggestion != null) {
                // Подсказка: нажми, и это станет главным делом
                AssistChip(
                    onClick = { vm.setFocus(suggestion) },
                    leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
                    label = { Text("Предложение: $suggestion", maxLines = 2) }
                )
            }
            Button(onClick = { vm.setFocus(text) }, enabled = text.isNotBlank()) { Text("Это главное") }
            return@SectionCard
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = f.done, onCheckedChange = { vm.toggleFocusDone(f) })
            Text(
                f.title,
                style = MaterialTheme.typography.titleLarge,
                textDecoration = if (f.done) TextDecoration.LineThrough else null
            )
        }
        if (f.done) {
            Text("Сделано. Остальное сегодня — по желанию.", color = MaterialTheme.colorScheme.tertiary)
        } else {
            val steps = f.stepList
            if (steps.isEmpty()) {
                Text("Разбей на 1–3 шага по 5–15 минут. Начни с самого лёгкого.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            steps.forEachIndexed { i, step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = f.stepDone(i), onCheckedChange = { vm.toggleStep(f, i) })
                    Text(step, textDecoration = if (f.stepDone(i)) TextDecoration.LineThrough else null)
                }
            }
            if (steps.size < 3) {
                var step by rememberSaveable { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = step, onValueChange = { step = it },
                        placeholder = { Text("Маленький шаг") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { vm.addStep(f, step); step = "" }, enabled = step.isNotBlank()) {
                        Icon(Icons.Default.Add, "Добавить шаг")
                    }
                }
            }
        }
        TextButton(onClick = { vm.clearFocus() }) { Text("Поменять дело") }
    }
}


@Composable
private fun HubCard(h: com.example.ali.hub.HubSnapshot) {
    val nav = com.example.ali.ui.LocalSectionNav.current
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Коротко", style = MaterialTheme.typography.titleMedium)
            HubRow(Icons.Default.School, "Учёба", h.studyLine(), MaterialTheme.colorScheme.onSurfaceVariant,
                badge = if (h.overdue > 0) "просрочено ${h.overdue}" else null) { nav("study") }
            HubRow(Icons.Default.Restaurant, "Еда", h.foodLine(), MaterialTheme.colorScheme.onSurfaceVariant) { nav("food") }
            HubRow(
                Icons.Default.AccountBalanceWallet, "Бюджет", h.budgetLine(),
                if (h.budget.weekLeft < 0) com.example.ali.ui.AliColors.Bad else MaterialTheme.colorScheme.onSurfaceVariant
            ) { nav("budget") }
        }
    }
}

@Composable
private fun HubRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, color: androidx.compose.ui.graphics.Color, badge: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = color, maxLines = 2)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


@Composable
private fun GeminiKeyCard(onSave: (String) -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var key by remember { mutableStateOf("") }
    SectionCard(accent = Amber) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ключ Gemini", style = MaterialTheme.typography.titleMedium)
            Text(
                "Вставь ключ один раз, и он заработает везде: Jarvis, фото еды, учёба. Скопируй его из старого приложения или с aistudio.google.com/apikey.",
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it.trim() },
                singleLine = true,
                placeholder = { Text("AIza…") },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { key = clipboard.getText()?.text?.trim().orEmpty() }) { Text("Вставить из буфера") }
                Button(enabled = key.length > 20, onClick = { onSave(key) }) { Text("Сохранить") }
            }
        }
    }
}
