package com.example.calories.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.calories.data.FoodEntry
import com.example.calories.ui.EstimateState
import com.example.calories.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFoodSheet(
    vm: MainViewModel,
    onDismiss: () -> Unit,
    openCamera: () -> Unit,
    openGallery: () -> Unit,
    openScanner: () -> Unit,
    onQuickAdded: (FoodEntry, Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state by vm.estimate.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            when (val s = state) {
                EstimateState.Idle -> InputStep(vm, openCamera, openGallery, openScanner, onQuickAdded)
                is EstimateState.Loading -> LoadingStep(s.preview)
                is EstimateState.Failed -> FailedStep(s, vm)
                is EstimateState.Ready -> {
                    Text("Проверь и сохрани", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    s.preview?.let { PhotoPreview(it) }
                    EntryEditor(
                        initial = s.draft,
                        saveLabel = "Сохранить",
                        onSave = { d, portion -> vm.saveDraft(d, portion); onDismiss() },
                        onCancel = onDismiss,
                        onRefine = if (s.draft.scalesWithGrams) null else ({ hint: String -> vm.refine(hint) })
                    )
                }
                is EstimateState.Manual -> {
                    Text("Ввести вручную", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    EntryEditor(
                        initial = s.draft,
                        saveLabel = "Сохранить",
                        onSave = { d, portion -> vm.saveDraft(d, portion); onDismiss() },
                        onCancel = onDismiss
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InputStep(
    vm: MainViewModel,
    openCamera: () -> Unit,
    openGallery: () -> Unit,
    openScanner: () -> Unit,
    onQuickAdded: (FoodEntry, Long) -> Unit
) {
    val text by vm.inputText.collectAsState()
    val recent by vm.recentFoods.collectAsState()
    val hasKey by vm.hasApiKey.collectAsState()

    Text("Что съел или выпил?", style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = openCamera, modifier = Modifier.weight(1f).height(56.dp)) {
            Icon(Icons.Filled.CameraAlt, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Сфоткать")
        }
        FilledTonalButton(onClick = openGallery, modifier = Modifier.weight(1f).height(56.dp)) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Галерея")
        }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(onClick = openScanner, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text("Штрихкод с упаковки")
    }
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = text,
        onValueChange = { vm.inputText.value = it },
        placeholder = { Text("Например: beef noodle soup в Salam Noodles, большая") },
        supportingText = { Text("Можно написать и потом сфоткать: текст поможет оценке") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) vm.estimateFromText(text) }),
        trailingIcon = {
            IconButton(onClick = { vm.estimateFromText(text) }, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Оценить")
            }
        },
        maxLines = 3,
        modifier = Modifier.fillMaxWidth()
    )
    if (!hasKey) {
        Text(
            "Чтобы считать по фото и тексту, вставь ключ Gemini во вкладке «Настройки».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary
        )
    }
    TextButton(onClick = { vm.startManual(text) }) {
        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text("Ввести цифры вручную")
    }

    if (recent.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(
            "Недавнее — нажми, чтобы добавить ещё раз",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            recent.forEach { food ->
                AssistChip(
                    onClick = { vm.repeatFood(food) { id -> onQuickAdded(food, id) } },
                    label = { Text("${food.name} · ${food.kcal}") }
                )
            }
        }
    }
}

@Composable
private fun LoadingStep(preview: Bitmap?) {
    preview?.let { PhotoPreview(it) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text("Считаю КБЖУ…", style = MaterialTheme.typography.titleMedium)
        Text(
            "Обычно 5–15 секунд",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FailedStep(s: EstimateState.Failed, vm: MainViewModel) {
    s.preview?.let { PhotoPreview(it) }
    Text("Не получилось оценить", style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(8.dp))
    Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = { vm.retry() }) {
            Text("Повторить")
        }
        OutlinedButton(onClick = { vm.startManual(s.text) }) { Text("Ввести вручную") }
    }
}

@Composable
private fun PhotoPreview(bmp: Bitmap) {
    Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "Фото еды",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .clip(RoundedCornerShape(18.dp))
    )
    Spacer(Modifier.height(12.dp))
}
