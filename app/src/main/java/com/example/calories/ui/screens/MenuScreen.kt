package com.example.calories.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.calories.ai.Recipe
import com.example.calories.ui.MainViewModel
import com.example.calories.ui.PlanStatus
import com.example.calories.ui.SuggestState
import com.example.calories.ui.components.SectionCard
import com.example.calories.ui.theme.MacroColors
import com.example.calories.util.fmt1
import java.util.Locale

@Composable
fun MenuScreen(vm: MainViewModel, onLogged: (String, Long) -> Unit) {
    val plan by vm.plan.collectAsState()
    val status by vm.planStatus.collectAsState()
    val checked by vm.checked.collectAsState()
    val suggest by vm.suggest.collectAsState()
    val kitchen by vm.kitchen.collectAsState()
    val hasKey by vm.hasApiKey.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Меню", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            if (!hasKey) {
                Text(
                    "Для этой вкладки нужен ключ Gemini (вкладка «Настройки»).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }

        // ---------- Что съесть сейчас ----------
        item {
            SectionCard {
                Text("Что съесть сейчас?", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Подскажет 3 варианта под оставшиеся на сегодня калории и белок: дома, в магазине и в кафе.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                when (val s = suggest) {
                    SuggestState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Думаю…")
                    }
                    is SuggestState.Failed -> {
                        Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        FilledTonalButton(onClick = { vm.suggestNow() }) { Text("Повторить") }
                    }
                    is SuggestState.Ready -> {
                        s.options.forEach { o ->
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Text(o.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${o.kcal} ккал · Б ${o.protein.fmt1()} · Ж ${o.fat.fmt1()} · У ${o.carbs.fmt1()}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MacroColors.Protein
                                )
                                if (o.how.isNotBlank()) {
                                    Text(o.how, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedButton(
                                    onClick = { vm.logQuick(o.name, o.kcal, o.protein, o.fat, o.carbs) { id -> onLogged(o.name, id) } },
                                    modifier = Modifier.padding(top = 4.dp)
                                ) { Text("Съел это") }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(onClick = { vm.suggestNow() }) { Text("Другие варианты") }
                    }
                    SuggestState.Idle -> Button(onClick = { vm.suggestNow() }) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Подсказать")
                    }
                }
            }
        }

        // ---------- План на неделю ----------
        item {
            SectionCard {
                Text("Готовка на неделю + покупки", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Рецепты в основном для рисоварки, готовишь сразу на 2–4 раза. Магазин: ${kitchen.store}. " +
                        "Бюджет ~RM ${kitchen.budgetRm}. Без: ${kitchen.allergies.ifBlank { "—" }}. Поменять можно в Настройках.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                when (val s = status) {
                    PlanStatus.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Составляю меню и список… до минуты")
                    }
                    is PlanStatus.Failed -> {
                        Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { vm.generatePlan() }) { Text("Повторить") }
                    }
                    PlanStatus.Idle -> Button(onClick = { vm.generatePlan() }) {
                        Text(if (plan == null) "Составить план" else "Новый план")
                    }
                }
            }
        }

        val p = plan
        if (p != null) {
            item { SectionTitle("Рецепты") }
            items(p.recipes) { r ->
                RecipeCard(r) { vm.logRecipe(r) { id -> onLogged(r.name, id) } }
            }

            item {
                val total = p.totalRm?.let { " · ~RM " + String.format(Locale.US, "%.0f", it) } ?: ""
                SectionTitle("Список покупок$total")
            }
            item {
                SectionCard {
                    p.shopping.groupBy { it.section }.forEach { (section, list) ->
                        Text(
                            section,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        list.forEach { item ->
                            val key = item.name + "|" + item.amount
                            val done = key in checked
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { vm.toggleChecked(key) }
                            ) {
                                Checkbox(checked = done, onCheckedChange = { vm.toggleChecked(key) })
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textDecoration = if (done) TextDecoration.LineThrough else null,
                                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (item.amount.isNotBlank()) {
                                        Text(item.amount, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                item.priceRm?.let {
                                    Text("RM " + String.format(Locale.US, "%.2f", it), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Цены примерные. Отмечай галочкой, что уже взял.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (p.snacks.isNotEmpty()) {
                item { SectionTitle("Перекусы и вкусняшки") }
                item {
                    SectionCard {
                        p.snacks.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${s.kcal} ккал · белок ${s.protein.fmt1()} г" + if (s.note.isNotBlank()) " · ${s.note}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = {
                                    vm.logQuick(s.name, s.kcal, s.protein, 0.0, 0.0) { id -> onLogged(s.name, id) }
                                }) { Text("+") }
                            }
                        }
                        Text(
                            "Всё равно проверяй состав на упаковке: «may contain peanuts / tree nuts».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            if (p.tips.isNotEmpty()) {
                item {
                    SectionCard {
                        Text("Советы", style = MaterialTheme.typography.titleMedium)
                        p.tips.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}

@Composable
private fun RecipeCard(r: Recipe, onLog: () -> Unit) {
    var open by rememberSaveable(r.name) { mutableStateOf(false) }
    SectionCard(modifier = Modifier.animateContentSize(), onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "${r.servings} порц." + (if (r.minutes > 0) " · ${r.minutes} мин" else "") +
                        " · ${r.kcal} ккал · Б ${r.protein.fmt1()} · Ж ${r.fat.fmt1()} · У ${r.carbs.fmt1()} на порцию",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text("Ингредиенты", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            r.ingredients.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(8.dp))
            Text("Как готовить", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            r.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)) }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onLog) { Text("Съел порцию") }
        }
    }
}
