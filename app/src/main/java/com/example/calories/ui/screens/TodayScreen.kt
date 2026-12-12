package com.example.calories.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.calories.data.FoodEntry
import com.example.calories.ui.EditorDraft
import com.example.calories.ui.MainViewModel
import com.example.calories.ui.components.CalorieRing
import com.example.calories.ui.components.MacroBar
import com.example.calories.ui.components.MacroTag
import com.example.calories.ui.components.ProgressLine
import com.example.calories.ui.components.SectionCard
import com.example.calories.ui.theme.MacroColors
import com.example.calories.util.dayTitle
import com.example.calories.util.timeOf
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    vm: MainViewModel,
    onOpenProgress: () -> Unit,
    onDeleted: (FoodEntry) -> Unit
) {
    val day by vm.day.collectAsState()
    val foods by vm.dayFoods.collectAsState()
    val water by vm.dayWater.collectAsState()
    val goals by vm.goals.collectAsState()
    val weights by vm.weights.collectAsState()
    var editing by remember { mutableStateOf<FoodEntry?>(null) }

    val kcal = foods.sumOf { it.kcal }
    val protein = foods.sumOf { it.protein }
    val fat = foods.sumOf { it.fat }
    val carbs = foods.sumOf { it.carbs }
    val today = LocalDate.now()
    val lastWeighDay = weights.lastOrNull()?.day
    val needWeigh = day == today && (lastWeighDay == null || today.toEpochDay() - lastWeighDay >= 7)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { vm.shiftDay(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Предыдущий день")
                }
                Text(
                    dayTitle(day),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { vm.goToday() },
                )
                IconButton(onClick = { vm.shiftDay(1) }, enabled = day.isBefore(today)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Следующий день")
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CalorieRing(eaten = kcal, goal = goals.kcal)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "$kcal из ${goals.kcal} ккал",
                            style = MaterialTheme.typography.titleMedium
                        )
                        MacroBar("Белки", protein, goals.protein, MacroColors.Protein)
                        MacroBar("Жиры", fat, goals.fat, MacroColors.Fat)
                        MacroBar("Углеводы", carbs, goals.carbs, MacroColors.Carbs)
                    }
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.WaterDrop, contentDescription = null, tint = MacroColors.Water)
                    Spacer(Modifier.width(8.dp))
                    Text("Вода", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        "${water} / ${goals.waterMl} мл",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(8.dp))
                ProgressLine(if (goals.waterMl > 0) water.toFloat() / goals.waterMl else 0f, MacroColors.Water)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { vm.addWater(250) }) { Text("+250") }
                    FilledTonalButton(onClick = { vm.addWater(500) }) { Text("+500") }
                    Spacer(Modifier.weight(1f))
                    if (water > 0) {
                        TextButton(onClick = { vm.undoWater() }) { Text("Отменить") }
                    }
                }
            }
        }

        // Взвешивание: одна тихая строка, «Позже» прячет её до завтра
        if (needWeigh) {
            item {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val prefs = remember { ctx.getSharedPreferences("calories_ui", android.content.Context.MODE_PRIVATE) }
                var snoozed by remember { mutableStateOf(prefs.getLong("weighSnooze", -1L) == today.toEpochDay()) }
                if (!snoozed) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MonitorWeight, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Пора взвеситься", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            prefs.edit().putLong("weighSnooze", today.toEpochDay()).apply()
                            snoozed = true
                        }) { Text("Позже") }
                        TextButton(onClick = onOpenProgress) { Text("Записать") }
                    }
                }
            }
        }

        item {
            Text(
                if (foods.isEmpty()) "Записей пока нет" else "Записи",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
            )
            if (foods.isEmpty()) {
                Text(
                    "Сфоткай блюдо или нажми «Добавить».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
        }

        items(foods, key = { it.id }) { food ->
            FoodRow(food) { editing = food }
        }
    }

    editing?.let { entry ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = sheetState) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding()
            ) {
                Text("Изменить запись", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                EntryEditor(
                    initial = EditorDraft.fromEntry(entry),
                    saveLabel = "Сохранить",
                    onSave = { d, portion -> vm.saveDraft(d, portion); editing = null },
                    onCancel = { editing = null },
                    onDelete = {
                        vm.deleteFood(entry.id)
                        onDeleted(entry)
                        editing = null
                    }
                )
            }
        }
    }
}

@Composable
private fun FoodRow(food: FoodEntry, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (food.isDrink) Icons.Filled.LocalCafe else Icons.Filled.Restaurant,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(food.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    timeOf(food.createdAt) + (food.grams?.let { " · ${it.roundToInt()} ${if (food.isDrink) "мл" else "г"}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MacroTag("Б", food.protein, MacroColors.Protein)
                    MacroTag("Ж", food.fat, MacroColors.Fat)
                    MacroTag("У", food.carbs, MacroColors.Carbs)
                }
            }
            Text("${food.kcal}", style = MaterialTheme.typography.titleLarge)
            Text(
                " ккал",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
