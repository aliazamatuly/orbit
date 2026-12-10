package com.example.jarvis.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun JarvisScreen(vm: JarvisViewModel, modifier: Modifier, openSettings: () -> Unit) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val chat by vm.chat.collectAsState()
    val quiet by vm.quiet.collectAsState()
    val state by vm.coreState.collectAsState()
    val level by vm.level.collectAsState()
    val partial by vm.partial.collectAsState()
    val pending by vm.pendingAction.collectAsState()
    val hasKey by vm.hasKey.collectAsState()
    val listenRequest by vm.listenRequest.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    val draft by vm.draft.collectAsState()
    LaunchedEffect(draft) {
        draft?.let { input = it; vm.draft.value = null }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.listen()
    }
    fun talk() {
        when (state) {
            CoreState.LISTENING -> vm.stopListening()
            CoreState.SPEAKING -> vm.speaker.stop()
            else -> {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.listen()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
    LaunchedEffect(listenRequest) {
        if (listenRequest) {
            vm.listenRequest.value = false
            talk()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(chat.size, pending) {
        if (chat.isNotEmpty()) listState.animateScrollToItem(chat.size)
    }

    Column(modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    JarvisCore(state, level, size = if (chat.isEmpty()) 160.dp else 96.dp, onClick = { talk() })
                    Text(
                        when (state) {
                            CoreState.IDLE -> "Нажми на круг и говори или напиши ниже"
                            CoreState.LISTENING -> partial.ifBlank { "Слушаю…" }
                            CoreState.THINKING -> "Думаю…"
                            CoreState.SPEAKING -> "Говорю… (нажмите, чтобы остановить)"
                        },
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Тихий режим: Jarvis отвечает только текстом
                    var quietMenu by remember { mutableStateOf(false) }
                    Box {
                        androidx.compose.material3.FilterChip(
                            selected = quiet != null,
                            onClick = { quietMenu = true },
                            label = { Text(if (quiet == null) "Говорит вслух" else "Тихо: $quiet") }
                        )
                        androidx.compose.material3.DropdownMenu(expanded = quietMenu, onDismissRequest = { quietMenu = false }) {
                            if (quiet != null) androidx.compose.material3.DropdownMenuItem(text = { Text("Говорить снова") }, onClick = { quietMenu = false; vm.setQuiet(0) })
                            listOf(60 to "Не говорить 1 час", 120 to "Не говорить 2 часа", 240 to "Не говорить 4 часа", -1 to "Не говорить, пока не включу").forEach { (m, l) ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(l) }, onClick = { quietMenu = false; vm.setQuiet(m) })
                            }
                        }
                    }
                }
            }

            if (!hasKey) {
                item {
                    SectionCard("Нужен ключ Gemini", accent = Amber) {
                        Text("Без ключа я могу только слушать. Ключ бесплатный, тот же, что в Study.")
                        Button(onClick = openSettings) { Text("Вставить ключ") }
                    }
                }
            }

            items(chat) { line ->
                Bubble(
                    line,
                    onCopy = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(line.text))
                        android.widget.Toast.makeText(context, "Скопировано", android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onEdit = if (line.fromUser) ({ input = line.text }) else null
                )
            }

            pending?.let { a ->
                item {
                    SectionCard("Подтвердите", accent = Amber) {
                        Text(a.label)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.confirmAction() }) { Text("Да") }
                            OutlinedButton(onClick = { vm.cancelAction() }) { Text("Нет") }
                        }
                    }
                }
            }
        }

        // Быстрые вопросы над полем ввода
        if (input.isBlank() && hasKey) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Что у меня сегодня?", "Сколько осталось денег?", "Запиши трату", "Что поесть?", "Запомни: ").forEach { q ->
                    androidx.compose.material3.SuggestionChip(
                        onClick = { if (q.endsWith(" ") || q == "Запиши трату") input = if (q == "Запиши трату") "Запиши трату " else q else vm.send(q) },
                        label = { Text(q.trim()) }
                    )
                }
            }
        }
        var confirmClear by rememberSaveable { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (chat.isNotEmpty() && input.isBlank()) {
                IconButton(onClick = { confirmClear = true }) { Icon(Icons.Default.DeleteSweep, "Очистить чат") }
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                placeholder = { Text("Написать Jarvis") },
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences
                ),
                modifier = Modifier.weight(1f)
            )
            if (input.isBlank()) {
                IconButton(onClick = { talk() }) { Icon(Icons.Default.Mic, "Говорить", tint = MaterialTheme.colorScheme.primary) }
            } else {
                IconButton(onClick = { vm.send(input); input = ""; keyboard?.hide() }) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Отправить", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (confirmClear) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Очистить чат?") },
                text = { Text("Все сообщения с Jarvis удалятся.") },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.clearChat(); confirmClear = false }) { Text("Очистить") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmClear = false }) { Text("Отмена") } }
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Bubble(line: JarvisViewModel.ChatLine, onCopy: () -> Unit, onEdit: (() -> Unit)?) {
    val mine = line.fromUser
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
      Box {
        Column(
            Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = {}, onLongClick = { menu = true })
                .background(
                    when {
                        line.isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                        mine -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    RoundedCornerShape(
                        topStart = 18.dp, topEnd = 18.dp,
                        bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (!mine) {
                Text("Jarvis", style = MaterialTheme.typography.labelMedium,
                    color = if (line.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            Text(line.text, style = MaterialTheme.typography.bodyLarge)
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Копировать") }, onClick = { menu = false; onCopy() })
            if (onEdit != null) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Изменить") }, onClick = { menu = false; onEdit() })
            }
        }
      }
    }
}
