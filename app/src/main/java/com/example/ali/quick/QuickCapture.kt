package com.example.ali.quick

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ali.AliApp
import com.example.ali.budget.BudgetMath
import com.example.ali.budget.BudgetWidget
import com.example.ali.budget.Category
import com.example.ali.ui.LocalSectionNav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Сохраняет то, что разобрал QuickParser. Всё локально, без интернета. */
object QuickCapture {
    class Done(val label: String, val undo: (suspend () -> Unit)?)

    /** Строка, которую не поняли: её подхватывает чат Jarvis. */
    val toJarvis = MutableStateFlow<String?>(null)

    /** Растёт после каждой записи или отмены: карточка «Коротко» обновляется сразу. */
    val changed = MutableStateFlow(0)

    private fun money(amount: Double, cur: String): String {
        val a = if (amount % 1.0 == 0.0) amount.toLong().toString() else "%.2f".format(java.util.Locale.US, amount).trimEnd('0').trimEnd('.')
        return if (cur == "KZT") "$a ₸" else "$a RM"
    }

    suspend fun save(context: Context, item: QuickItem): Done = withContext(Dispatchers.IO) {
        val app = context.applicationContext as AliApp
        val today = LocalDate.now()
        when (item) {
            is QuickItem.Expense, is QuickItem.Income -> {
                val income = item is QuickItem.Income
                val amount = if (item is QuickItem.Expense) item.amount else (item as QuickItem.Income).amount
                val cur = (if (item is QuickItem.Expense) item.currency else (item as QuickItem.Income).currency)
                    ?: app.budget.config.value.inputCurrency
                val note = if (item is QuickItem.Expense) item.note else (item as QuickItem.Income).note
                val cat = if (income) Category.OTHER else Category.guess(note)
                val e = app.budget.add(amount, cur, cat, note, source = "quick", isIncome = income)
                BudgetWidget.refresh(context)
                val left = app.budget.summary().weekLeft
                Done(
                    (if (income) "Пополнение +" else "Трата −") + money(amount, cur) +
                        (if (note.isNotBlank()) " · $note" else "") + " · на неделю ${BudgetMath.kztSigned(left)}"
                ) { app.budget.delete(e.id); BudgetWidget.refresh(context) }
            }
            is QuickItem.Water -> {
                val repo = app.caloriesContainer.repository
                repo.addWater(today.toEpochDay(), item.ml)
                com.example.calories.widget.CaloriesWidgetUpdater.refreshAll(context)
                Done("Вода +${item.ml} мл") {
                    repo.removeLastWater(today.toEpochDay())
                    com.example.calories.widget.CaloriesWidgetUpdater.refreshAll(context)
                }
            }
            is QuickItem.Food -> {
                val repo = app.caloriesContainer.repository
                val id = repo.addFood(
                    com.example.calories.data.FoodEntry(
                        day = today.toEpochDay(), createdAt = System.currentTimeMillis(), name = item.name,
                        grams = null, kcal = item.kcal, protein = 0.0, fat = 0.0, carbs = 0.0, note = "быстрая строка"
                    )
                )
                com.example.calories.widget.CaloriesWidgetUpdater.refreshAll(context)
                Done("Еда: ${item.name} · ${item.kcal} ккал") {
                    repo.deleteFood(id)
                    com.example.calories.widget.CaloriesWidgetUpdater.refreshAll(context)
                }
            }
            is QuickItem.Workout -> {
                val parsed = com.example.jarvis.gym.WorkoutParser.parse(item.text)
                com.example.jarvis.gym.WorkoutRepo.save(
                    com.example.jarvis.data.JarvisDatabase.get(context).dao(), parsed, today.toEpochDay()
                )
                Done("Тренировка: " + parsed.joinToString("; ") {
                    "${it.name} ${com.example.jarvis.gym.WorkoutParser.formatSets(it.sets)}"
                }, null)
            }
        }
    }
}

/**
 * Одна строка для быстрой записи: «-18 обед», «+250 вода», «550 ккал курица», «жим 60x8».
 * Что не поняла, отправляет в Jarvis.
 */
@Composable
fun QuickCaptureBar(modifier: Modifier = Modifier, hint: String = "Быстро: -18 обед, +250 вода, 550 ккал") {
    val context = LocalContext.current
    val nav = LocalSectionNav.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf("") }
    var done by remember { mutableStateOf<QuickCapture.Done?>(null) }
    var shownAt by remember { mutableStateOf(0L) }

    fun submit() {
        val t = text.trim()
        if (t.isEmpty()) return
        text = ""
        keyboard?.hide()
        if (com.example.ali.todo.TaskPicker.isTrigger(t)) {
            com.example.ali.todo.WhatToDo.open.value = true
            nav("jarvis")
            return
        }
        val item = QuickParser.parse(t)
        if (item == null) {
            QuickCapture.toJarvis.value = t
            nav("jarvis")
            return
        }
        scope.launch {
            done = runCatching { QuickCapture.save(context, item) }.getOrElse { QuickCapture.Done("Не получилось записать", null) }
            QuickCapture.changed.value++
            shownAt = System.currentTimeMillis()
        }
    }

    LaunchedEffect(shownAt) {
        if (shownAt > 0) { delay(7_000); done = null }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(200) },
            placeholder = { Text(hint, maxLines = 1) },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(onClick = { submit() }, enabled = text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Записать")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        AnimatedVisibility(visible = done != null) {
            val d = done
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.tertiary)
                Text(
                    " Записано: ${d?.label.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                if (d?.undo != null) {
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { d.undo.invoke() }
                            QuickCapture.changed.value++
                            done = null
                        }
                    }) { Text("Отменить") }
                }
            }
        }
    }
}
