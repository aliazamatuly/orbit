package com.example.ali.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ali.digest.Digest
import com.example.ali.digest.openLink
import com.example.ali.ui.LocalSectionNav
import com.example.jarvis.ui.Amber
import com.example.jarvis.ui.Mint
import com.example.jarvis.ui.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Кнопка «Что поделать?» и одно дело: «Сделал» / «Другое» / «Не сейчас».
 * [goTo] — вкладка Jarvis (gym), [openDigest] — полный дайджест.
 */
@Composable
fun WhatToDoCard(goTo: (String) -> Unit, openDigest: () -> Unit) {
    val c = LocalContext.current
    val nav = LocalSectionNav.current
    val req by WhatToDo.open.collectAsState()
    val ver by WhatToDo.changed.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    var pos by remember { mutableIntStateOf(0) }
    var sessionDone by remember { mutableStateOf(setOf<String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    val doneToday = remember(ver) { WhatToDo.doneToday(c) }
    val streak = remember(ver) { WhatToDo.streak(c) }

    LaunchedEffect(req) {
        if (req) { expanded = true; pos = 0; message = null; WhatToDo.open.value = false }
    }
    LaunchedEffect(expanded, ver, sessionDone) {
        if (expanded) queue = withContext(Dispatchers.IO) { WhatToDo.queue(c, sessionDone) }
    }

    if (!expanded) {
        Button(onClick = { expanded = true; pos = 0; message = null }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Bolt, null, Modifier.size(18.dp))
            Text(" Что поделать?")
            if (doneToday > 0) Text("  · сделано $doneToday", style = MaterialTheme.typography.labelMedium)
        }
        return
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Bolt, null, Modifier.size(20.dp), tint = Amber)
            Spacer(Modifier.width(10.dp))
            Text("Одно дело на сейчас", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { expanded = false }) { Icon(Icons.Default.Close, "Закрыть") }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Mint) }
        val s = queue.takeIf { it.isNotEmpty() }?.let { it[pos % it.size] }
        if (s == null) {
            Text("Список дел пуст. Добавь дела в настройках Jarvis.", style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }
        Text(s.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!s.title.contains("мин")) Text("≈ ${s.minutes} мин", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.kind == "deadline") Text("срок скоро", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            if (s.tag.isNotBlank()) Text("от: ${s.tag}", style = MaterialTheme.typography.labelMedium, color = Amber)
        }
        // Как начать: одна кнопка, если есть куда вести
        when (s.kind) {
            "news" -> AssistChip(onClick = openDigest, label = { Text(
                Digest.dadItem(c)?.let { "Открыть: " + it.text.take(40) + "…" } ?: "Открыть дайджест") })
            "gym" -> AssistChip(onClick = { goTo("gym") }, label = { Text("Открыть «Зал»") })
            "deadline" -> AssistChip(onClick = { nav("study") }, label = { Text("Открыть «Учёбу»") })
            "python" -> AssistChip(onClick = { openLink(c, "https://platform.datagroup.academy/course-learn/python-start") },
                label = { Text("Открыть курс Python") })
            else -> {}
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val n = WhatToDo.markDone(c, s)
                sessionDone = sessionDone + s.key
                pos = 0
                message = TaskPicker.afterDone(n) ?: "Отлично. Сделано сегодня: $n."
            }) { Text("Сделал") }
            OutlinedButton(onClick = { pos++; message = null }) { Text("Другое") }
            TextButton(onClick = { expanded = false }) { Text("Не сейчас") }
        }
        if (streak >= 2) Text("Дней подряд с делами: $streak", style = MaterialTheme.typography.bodySmall, color = Amber)
    }
}

/** Настройки: свой список дел (добавить, убрать, минуты, от кого). */
@Composable
fun WhatToDoSettingsCard() {
    val c = LocalContext.current
    val ver by WhatToDo.changed.collectAsState()
    val tasks = remember(ver) { WhatToDo.tasks(c) }
    var title by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("20") }
    var tag by remember { mutableStateOf("") }
    SectionCard("Что поделать?", icon = Icons.Default.Bolt) {
        Text("Кнопка на главном показывает одно дело. Сначала сроки в ближайшие 48 часов, потом этот список по кругу.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tasks.forEachIndexed { i, t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.title + (if (t.title.contains("мин")) "" else " · ${t.minutes} мин") + (if (t.tag.isNotBlank()) " · ${t.tag}" else ""),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = { WhatToDo.setTasks(c, tasks.filterIndexed { j, _ -> j != i }) }) { Text("Убрать") }
            }
        }
        OutlinedTextField(value = title, onValueChange = { title = it.take(80) }, label = { Text("Новое дело") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = minutes, onValueChange = { v -> minutes = v.filter { it.isDigit() }.take(3) },
                label = { Text("мин") }, singleLine = true, modifier = Modifier.width(90.dp))
            listOf("" to "ни от кого", "папа" to "папа", "мама" to "мама").forEach { (v, l) ->
                FilterChip(selected = tag == v, onClick = { tag = v }, label = { Text(l) })
            }
        }
        Row {
            TextButton(enabled = title.isNotBlank(), onClick = {
                WhatToDo.setTasks(c, tasks + TodoTask(title.trim(), (minutes.toIntOrNull() ?: 20).coerceIn(5, 120), "custom", tag))
                title = ""
            }) { Text("Добавить") }
            TextButton(onClick = { WhatToDo.resetTasks(c) }) { Text("Вернуть стандартный список") }
        }
    }
}
