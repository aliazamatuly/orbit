package com.example.study.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormatter = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale("ru"))
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Две кнопки: дата (календарь) и время (часы). Возвращает выбранный момент в epoch ms. */
@Composable
fun DateTimePickerField(
    epochMs: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val zone = ZoneId.systemDefault()
    val current = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDateTime()
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { showDate = true }, modifier = Modifier.weight(1.6f)) {
            Icon(Icons.Filled.CalendarMonth, contentDescription = null)
            Text("  " + current.format(dayFormatter))
        }
        FilledTonalButton(onClick = { showTime = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Schedule, contentDescription = null)
            Text("  " + current.format(timeFormatter))
        }
    }

    if (showDate) {
        DatePickerDialogSimple(
            initial = current.toLocalDate(),
            onDismiss = { showDate = false },
            onPicked = { date ->
                showDate = false
                onChange(LocalDateTime.of(date, current.toLocalTime()).atZone(zone).toInstant().toEpochMilli())
            }
        )
    }
    if (showTime) {
        TimePickerDialogSimple(
            initial = current.toLocalTime(),
            onDismiss = { showTime = false },
            onPicked = { time ->
                showTime = false
                onChange(LocalDateTime.of(current.toLocalDate(), time).atZone(zone).toInstant().toEpochMilli())
            }
        )
    }
}

/** Кнопка выбора только даты (например, начало семестра). */
@Composable
fun DatePickerButton(
    date: LocalDate?,
    placeholder: String,
    onPicked: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    var show by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { show = true }, modifier = modifier) {
        Icon(Icons.Filled.CalendarMonth, contentDescription = null)
        Text("  " + (date?.format(dayFormatter) ?: placeholder))
    }
    if (show) {
        DatePickerDialogSimple(
            initial = date ?: LocalDate.now(),
            onDismiss = { show = false },
            onPicked = {
                show = false
                onPicked(it)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialogSimple(
    initial: LocalDate,
    onDismiss: () -> Unit,
    onPicked: (LocalDate) -> Unit
) {
    // DatePicker работает с полуночью по UTC
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) {
                    onPicked(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                } else {
                    onDismiss()
                }
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialogSimple(
    initial: LocalTime,
    onDismiss: () -> Unit,
    onPicked: (LocalTime) -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = true
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Время") },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onPicked(LocalTime.of(state.hour, state.minute)) }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
