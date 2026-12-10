package com.example.calories.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.calories.ui.EditorDraft
import com.example.calories.ui.theme.MacroColors
import com.example.calories.util.fmt1
import com.example.calories.util.toNumberOrNull
import kotlin.math.roundToInt

private val portions = listOf(0.5 to "½", 0.75 to "¾", 1.0 to "1", 1.25 to "1¼", 1.5 to "1½", 2.0 to "2")

/**
 * Редактор записи: название, вес, КБЖУ, размер порции.
 * Значения в полях — на 1 порцию, при сохранении умножаются на выбранную порцию.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditor(
    initial: EditorDraft,
    saveLabel: String,
    onSave: (EditorDraft, Double) -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onRefine: ((String) -> Unit)? = null
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var grams by remember(initial) { mutableStateOf(initial.grams?.fmt1().orEmpty()) }
    var kcal by remember(initial) { mutableStateOf(if (initial.kcal > 0) initial.kcal.toString() else "") }
    var protein by remember(initial) { mutableStateOf(numText(initial.protein)) }
    var fat by remember(initial) { mutableStateOf(numText(initial.fat)) }
    var carbs by remember(initial) { mutableStateOf(numText(initial.carbs)) }
    var isDrink by remember(initial) { mutableStateOf(initial.isDrink) }
    var portion by remember(initial) { mutableDoubleStateOf(1.0) }
    var hint by remember(initial) { mutableStateOf("") }

    val p = protein.toNumberOrNull() ?: 0.0
    val f = fat.toNumberOrNull() ?: 0.0
    val c = carbs.toNumberOrNull() ?: 0.0
    // Если калории не указаны, считаем их из БЖУ
    val k = kcal.toNumberOrNull() ?: (p * 4 + f * 9 + c * 4)

    Column(Modifier.fillMaxWidth()) {
        initial.allergyWarning?.let { warning ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Осторожно: аллерген", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(warning, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (initial.comment != null || initial.confidence != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp)) {
                    initial.confidence?.let {
                        Text(
                            "Точность оценки: ${confidenceRu(it)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    initial.comment?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (initial.items.size > 1) {
                        Spacer(Modifier.height(4.dp))
                        initial.items.forEach { item ->
                            Text(
                                "• ${item.name}" + (item.grams?.let { " ~${it.roundToInt()} г" } ?: "") + " — ${item.kcal} ккал",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Название") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(grams, { newText ->
                grams = newText
                // Данные с упаковки: пересчитываем КБЖУ под новый вес
                val base = initial.grams
                val g = newText.toNumberOrNull()
                if (initial.scalesWithGrams && base != null && base > 0 && g != null && g > 0) {
                    val ratio = g / base
                    kcal = (initial.kcal * ratio).roundToInt().toString()
                    protein = (initial.protein * ratio).fmt1()
                    fat = (initial.fat * ratio).fmt1()
                    carbs = (initial.carbs * ratio).fmt1()
                }
            }, if (isDrink) "Объём, мл" else "Вес, г", Modifier.weight(1f))
            NumberField(kcal, { kcal = it }, "Ккал", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(protein, { protein = it }, "Белки", Modifier.weight(1f))
            NumberField(fat, { fat = it }, "Жиры", Modifier.weight(1f))
            NumberField(carbs, { carbs = it }, "Углев.", Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text("Это напиток", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = isDrink, onCheckedChange = { isDrink = it })
        }

        Text("Порция", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            portions.forEach { (value, label) ->
                FilterChip(
                    selected = portion == value,
                    onClick = { portion = value },
                    label = { Text("×$label") }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Итого: ${(k * portion).roundToInt()} ккал",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Б ${(p * portion).fmt1()}", color = MacroColors.Protein, style = MaterialTheme.typography.labelLarge)
            Text("Ж ${(f * portion).fmt1()}", color = MacroColors.Fat, style = MaterialTheme.typography.labelLarge)
            Text("У ${(c * portion).fmt1()}", color = MacroColors.Carbs, style = MaterialTheme.typography.labelLarge)
            val g = grams.toNumberOrNull()
            if (g != null) {
                Text(
                    "${(g * portion).roundToInt()} ${if (isDrink) "мл" else "г"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        if (onRefine != null) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = hint,
                onValueChange = { hint = it },
                label = { Text("Уточнить (например: «порция маленькая», «без риса»)") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { if (hint.isNotBlank()) onRefine(hint) }, enabled = hint.isNotBlank()) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = "Пересчитать")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Отмена") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name,
                            grams = grams.toNumberOrNull(),
                            kcal = k.roundToInt(),
                            protein = p,
                            fat = f,
                            carbs = c,
                            isDrink = isDrink
                        ),
                        portion
                    )
                },
                enabled = name.isNotBlank() || k > 0
            ) { Text(saveLabel) }
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

private fun numText(v: Double): String = if (v > 0) v.fmt1() else ""

private fun confidenceRu(c: String): String = when (c.lowercase()) {
    "high" -> "высокая"
    "low" -> "низкая, проверь цифры"
    else -> "средняя"
}
