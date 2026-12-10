package com.example.calories.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.calories.data.Kitchen
import com.example.calories.domain.GoalCalculator
import com.example.calories.domain.Goals
import com.example.calories.domain.Profile
import com.example.calories.ui.MainViewModel
import com.example.calories.ui.components.SectionCard
import com.example.calories.util.fmt1
import com.example.calories.util.toNumberOrNull
import kotlin.math.roundToInt

private val activities = listOf(
    1.2 to "Почти не двигаюсь",
    1.375 to "Зал 1–3 раза в нед.",
    1.55 to "Зал 3–5 раз в нед.",
    1.725 to "Тренировки каждый день"
)

private val deficits = listOf(
    300 to "Мягко",
    500 to "Обычно",
    750 to "Быстрее"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, showMessage: (String) -> Unit) {
    val profile by vm.profile.collectAsState()
    val goals by vm.goals.collectAsState()
    val model by vm.model.collectAsState()
    val region by vm.region.collectAsState()
    val hasKey by vm.hasApiKey.collectAsState()
    val keyTail by vm.apiKeyTail.collectAsState()
    val focus = LocalFocusManager.current
    val uri = LocalUriHandler.current

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, top = 4.dp))

        // ---------- Профиль и расчёт цели ----------
        var male by remember(profile) { mutableStateOf(profile.male) }
        var age by remember(profile) { mutableStateOf(profile.age.toString()) }
        var height by remember(profile) { mutableStateOf(profile.heightCm.toString()) }
        var weight by remember(profile) { mutableStateOf(profile.weightKg.fmt1()) }
        var activity by remember(profile) { mutableStateOf(profile.activity) }
        var deficit by remember(profile) { mutableStateOf(profile.deficit) }
        var gym by remember(profile) { mutableStateOf(profile.gym) }

        val draftProfile = Profile(
            male = male,
            age = age.toNumberOrNull()?.roundToInt() ?: profile.age,
            heightCm = height.toNumberOrNull()?.roundToInt() ?: profile.heightCm,
            weightKg = weight.toNumberOrNull() ?: profile.weightKg,
            activity = activity,
            deficit = deficit,
            gym = gym
        )
        val suggested = GoalCalculator.calculate(draftProfile)

        SectionCard {
            Text("Профиль и цель", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = male, onClick = { male = true }, label = { Text("Мужчина") })
                FilterChip(selected = !male, onClick = { male = false }, label = { Text("Женщина") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(age, { age = it }, "Возраст", Modifier.weight(1f))
                NumField(height, { height = it }, "Рост, см", Modifier.weight(1f))
                NumField(weight, { weight = it }, "Вес, кг", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text("Активность", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                activities.forEach { (v, label) ->
                    FilterChip(selected = activity == v, onClick = { activity = v }, label = { Text(label) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Хожу в зал", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Больше белка, чтобы худеть за счёт жира, а не мышц",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = gym, onCheckedChange = { gym = it })
            }
            Text("Темп похудения", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                deficits.forEach { (v, label) ->
                    FilterChip(selected = deficit == v, onClick = { deficit = v }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            val maintenance = GoalCalculator.maintenance(draftProfile)
            Text(
                "Поддержание веса: ~$maintenance ккал в день",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Цель: ${suggested.kcal} ккал · Б ${suggested.protein} · Ж ${suggested.fat} · У ${suggested.carbs} г",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Примерно −${GoalCalculator.weeklyLossKg(draftProfile, suggested.kcal).fmt1()} кг в неделю. Вода: ${suggested.waterMl} мл.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Это общая оценка по формуле, не медицинский совет. Ниже ${GoalCalculator.minimumKcal(draftProfile)} ккал приложение цель не ставит.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                vm.saveProfile(draftProfile)
                vm.saveGoals(suggested)
                focus.clearFocus()
                showMessage("Цель обновлена: ${suggested.kcal} ккал")
            }) { Text("Применить эту цель") }
        }

        // ---------- Цели вручную ----------
        var gKcal by remember(goals) { mutableStateOf(goals.kcal.toString()) }
        var gP by remember(goals) { mutableStateOf(goals.protein.toString()) }
        var gF by remember(goals) { mutableStateOf(goals.fat.toString()) }
        var gC by remember(goals) { mutableStateOf(goals.carbs.toString()) }
        var gW by remember(goals) { mutableStateOf(goals.waterMl.toString()) }
        SectionCard {
            Text("Цели вручную", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(gKcal, { gKcal = it }, "Ккал", Modifier.weight(1f))
                NumField(gW, { gW = it }, "Вода, мл", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(gP, { gP = it }, "Белки", Modifier.weight(1f))
                NumField(gF, { gF = it }, "Жиры", Modifier.weight(1f))
                NumField(gC, { gC = it }, "Углев.", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = {
                vm.saveGoals(
                    Goals(
                        kcal = gKcal.toNumberOrNull()?.roundToInt() ?: goals.kcal,
                        protein = gP.toNumberOrNull()?.roundToInt() ?: goals.protein,
                        fat = gF.toNumberOrNull()?.roundToInt() ?: goals.fat,
                        carbs = gC.toNumberOrNull()?.roundToInt() ?: goals.carbs,
                        waterMl = gW.toNumberOrNull()?.roundToInt() ?: goals.waterMl
                    )
                )
                focus.clearFocus()
                showMessage("Цели сохранены")
            }) { Text("Сохранить цели") }
        }

        // ---------- Напоминания ----------
        val reminders by vm.remindersEnabled.collectAsState()
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Напоминания", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Если не записал обед (14–16), мало воды (20–22), пора взвеситься (раз в неделю, утром) и итоги недели (воскресенье вечером).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = reminders, onCheckedChange = { vm.setReminders(it) })
            }
        }

        // ---------- Кухня и аллергии ----------
        val kitchen by vm.kitchen.collectAsState()
        var allergies by remember(kitchen) { mutableStateOf(kitchen.allergies) }
        var store by remember(kitchen) { mutableStateOf(kitchen.store) }
        var equipment by remember(kitchen) { mutableStateOf(kitchen.equipment) }
        var budget by remember(kitchen) { mutableStateOf(kitchen.budgetRm.toString()) }
        SectionCard {
            Text("Аллергии и кухня", style = MaterialTheme.typography.titleMedium)
            Text(
                "Учитывается при оценке еды (предупредит об орехах) и в рецептах.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(allergies, { allergies = it }, label = { Text("Аллергии") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(store, { store = it }, label = { Text("Где покупаю продукты") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(equipment, { equipment = it }, label = { Text("На чём готовлю") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            NumField(budget, { budget = it }, "Бюджет на неделю, RM", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = {
                vm.saveKitchen(
                    Kitchen(
                        allergies = allergies,
                        store = store,
                        equipment = equipment,
                        budgetRm = budget.toNumberOrNull()?.roundToInt() ?: kitchen.budgetRm
                    )
                )
                focus.clearFocus()
                showMessage("Сохранено")
            }) { Text("Сохранить") }
        }

        // ---------- Gemini ----------
        var keyInput by remember { mutableStateOf("") }
        var modelInput by remember(model) { mutableStateOf(model) }
        var regionInput by remember(region) { mutableStateOf(region) }
        SectionCard {
            Text("Gemini (оценка по фото и тексту)", style = MaterialTheme.typography.titleMedium)
            Text(
                if (hasKey) "Ключ сохранён (…$keyTail). Чтобы заменить, вставь новый." else "Ключ не задан. Возьми бесплатный ключ на aistudio.google.com/apikey.",
                style = MaterialTheme.typography.bodySmall,
                color = if (hasKey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it.trim() },
                label = { Text("Gemini API ключ") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = modelInput,
                onValueChange = { modelInput = it },
                label = { Text("Модель") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = regionInput,
                onValueChange = { regionInput = it },
                label = { Text("Где ты обычно ешь (помогает оценить порции)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    vm.saveAiSettings(keyInput, modelInput, regionInput)
                    keyInput = ""
                    focus.clearFocus()
                    showMessage("Сохранено")
                }) { Text("Сохранить") }
                FilledTonalButton(onClick = { uri.openUri("https://aistudio.google.com/apikey") }) {
                    Text("Получить ключ")
                }
            }
        }

        Text(
            "Записи хранятся только на телефоне и работают без интернета. Интернет нужен только для оценки по фото и тексту.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
        )
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun NumField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}
