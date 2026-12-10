package com.example.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.Days
import com.example.jarvis.core.TimeText
import com.example.jarvis.data.AlarmEntity
import com.example.jarvis.data.ReminderEntity
import com.example.jarvis.data.ReminderType
import com.example.jarvis.data.kind
import java.time.Duration
import java.time.ZonedDateTime

@Composable
fun RoutineScreen(vm: JarvisViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val alarms by vm.alarms.collectAsState()
    val reminders by vm.reminders.collectAsState()

    var editAlarm by remember { mutableStateOf<AlarmEntity?>(null) }
    var newAlarm by remember { mutableStateOf(false) }
    var editReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    var newReminder by remember { mutableStateOf(false) }
    /** Действие, которое требует решить пример (защита от выключения будильника сонным). */
    var guarded by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun needsGuard(a: AlarmEntity): Boolean {
        val next = AlarmController.nextFor(a) ?: return false
        return Duration.between(ZonedDateTime.now(), next).toHours() < 12
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard("Будильник", accent = Amber, icon = Icons.Default.Alarm) {
                Text(
                    "Звонит, пока не решишь ${settings.mathCount} примера. Потом ${settings.requiredChecks} проверки " +
                        "«ты не спишь?» каждые ${settings.checkIntervalMinutes} мин. Если не реагируешь, " +
                        "звонит снова через ${settings.retryMinutes} мин.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                alarms.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().clickable { editAlarm = a }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(TimeText.hm(a.timeMinutes), style = MaterialTheme.typography.headlineMedium)
                            Text("${a.label} · ${Days.describe(a.daysMask)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = a.enabled, onCheckedChange = { on ->
                            val action = { vm.saveAlarm(a.copy(enabled = on)) }
                            if (!on && needsGuard(a)) { guarded = action } else { action() }
                        })
                    }
                }
                OutlinedButton(onClick = { newAlarm = true }) {
                    Icon(Icons.Default.Add, null); Text(" Добавить будильник")
                }
            }
        }

        item {
            SectionCard("Напоминания", icon = Icons.Default.NotificationsActive) {
                reminders.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { editReminder = r }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(r.kind.color().copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(r.kind.icon(), null, Modifier.size(20.dp), tint = r.kind.color()) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.titleMedium)
                            Text(describe(r), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = r.enabled, onCheckedChange = { vm.saveReminder(r.copy(enabled = it)) })
                    }
                }
                OutlinedButton(onClick = { newReminder = true }) {
                    Icon(Icons.Default.Add, null); Text(" Добавить напоминание")
                }
            }
        }
    }

    if (newAlarm || editAlarm != null) {
        val a = editAlarm
        AlarmEditDialog(
            initial = a,
            onDismiss = { newAlarm = false; editAlarm = null },
            onSave = { vm.saveAlarm(it); newAlarm = false; editAlarm = null },
            onDelete = if (a == null) null else {
                {
                    val action = { vm.deleteAlarm(a) }
                    if (needsGuard(a)) { guarded = action } else { action() }
                    editAlarm = null
                }
            }
        )
    }
    if (newReminder || editReminder != null) {
        val r = editReminder
        ReminderEditDialog(
            initial = r,
            onDismiss = { newReminder = false; editReminder = null },
            onSave = { vm.saveReminder(it); newReminder = false; editReminder = null },
            onTest = if (r == null) null else { { vm.testReminder(r) } },
            onDelete = if (r == null) null else { { vm.deleteReminder(r); editReminder = null } }
        )
    }
    guarded?.let { action ->
        GuardDialog(onDismiss = { guarded = null }, onPassed = { action(); guarded = null })
    }
}

private fun describe(r: ReminderEntity): String = buildString {
    append(r.kind.label).append(" · ")
    val once = r.onceEpochDay
    if (once != null) {
        append("${java.time.LocalDate.ofEpochDay(once)} в ${TimeText.hm(r.startMinutes)}")
        if (!r.enabled) append(" · прошло")
        return@buildString
    }
    if (r.intervalMinutes > 0 && r.endMinutes != null) {
        append("${TimeText.hm(r.startMinutes)}–${TimeText.hm(r.endMinutes)} каждые ${r.intervalMinutes} мин")
    } else {
        append(TimeText.hm(r.startMinutes))
    }
    append(" · ").append(Days.describe(r.daysMask))
    if (r.nagMinutes > 0 && r.nagMax > 0) append(" · повтор до «Готово»")
}

@Composable
private fun GuardDialog(onDismiss: () -> Unit, onPassed: () -> Unit) {
    val problem = remember { MathProblem.random() }
    var answer by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Точно выключить?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Будильник скоро зазвонит. Чтобы выключить его, реши пример. Сонный ты так не сможет")
                Text("${problem.text} = ?", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(
                    value = answer, onValueChange = { v -> answer = v.filter { it.isDigit() } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onPassed, enabled = answer.toIntOrNull() == problem.answer) { Text("Выключить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Оставить") } }
    )
}

@Composable
private fun AlarmEditDialog(
    initial: AlarmEntity?,
    onDismiss: () -> Unit,
    onSave: (AlarmEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    val base = initial ?: AlarmEntity(timeMinutes = 10 * 60, daysMask = Days.WEEKDAYS)
    var time by remember { mutableIntStateOf(base.timeMinutes) }
    var days by remember { mutableIntStateOf(base.daysMask) }
    var label by remember { mutableStateOf(base.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новый будильник" else "Будильник") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TimeButton(time, { time = it })
                DayChips(days) { days = it }
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Подпись") }, singleLine = true)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Удалить будильник", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(base.copy(timeMinutes = time, daysMask = days, label = label.ifBlank { "Подъём" }, enabled = true))
            }, enabled = days != 0) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderEditDialog(
    initial: ReminderEntity?,
    onDismiss: () -> Unit,
    onSave: (ReminderEntity) -> Unit,
    onTest: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val base = initial ?: ReminderEntity(title = "", startMinutes = 12 * 60)
    var title by remember { mutableStateOf(base.title) }
    var message by remember { mutableStateOf(base.message) }
    var type by remember { mutableStateOf(base.kind) }
    var start by remember { mutableIntStateOf(base.startMinutes) }
    var days by remember { mutableIntStateOf(base.daysMask) }
    var repeatDay by remember { mutableStateOf(base.intervalMinutes > 0 && base.endMinutes != null) }
    var interval by remember { mutableIntStateOf(if (base.intervalMinutes > 0) base.intervalMinutes else 120) }
    var end by remember { mutableIntStateOf(base.endMinutes ?: (22 * 60)) }
    var nag by remember { mutableStateOf(base.nagMinutes > 0 && base.nagMax > 0) }
    var nagMinutes by remember { mutableIntStateOf(if (base.nagMinutes > 0) base.nagMinutes else 15) }
    var nagMax by remember { mutableIntStateOf(if (base.nagMax > 0) base.nagMax else 3) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новое напоминание" else "Напоминание") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("Текст") })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ReminderType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                    }
                }
                TimeButton(start, { start = it }, label = if (repeatDay) "С" else "В")
                DayChips(days) { days = it }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Повторять в течение дня", Modifier.weight(1f))
                    Switch(checked = repeatDay, onCheckedChange = { repeatDay = it })
                }
                if (repeatDay) {
                    Stepper("Каждые", interval, " мин") { interval = it.coerceIn(15, 240) }
                    TimeButton(end, { end = it }, label = "До")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Напоминать, пока не нажму «Готово»", Modifier.weight(1f))
                    Switch(checked = nag, onCheckedChange = { nag = it })
                }
                if (nag) {
                    Stepper("Каждые", nagMinutes, " мин") { nagMinutes = it.coerceIn(5, 60) }
                    Stepper("Не больше", nagMax, " раз") { nagMax = it.coerceIn(1, 12) }
                }
                Row {
                    if (onTest != null) TextButton(onClick = onTest) { Text("Показать через 5 сек") }
                    if (onDelete != null) TextButton(onClick = onDelete) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && days != 0,
                onClick = {
                    onSave(
                        base.copy(
                            title = title.trim(),
                            message = message.trim(),
                            type = type.name,
                            startMinutes = start,
                            daysMask = days,
                            intervalMinutes = if (repeatDay) interval else 0,
                            endMinutes = if (repeatDay) end else null,
                            nagMinutes = if (nag) nagMinutes else 0,
                            nagMax = if (nag) nagMax else 0,
                            enabled = true
                        )
                    )
                }
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
