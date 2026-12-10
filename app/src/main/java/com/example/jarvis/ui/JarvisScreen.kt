package com.example.jarvis.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
    val chat by vm.chat.collectAsState()
    val state by vm.coreState.collectAsState()
    val level by vm.level.collectAsState()
    val partial by vm.partial.collectAsState()
    val pending by vm.pendingAction.collectAsState()
    val hasKey by vm.hasKey.collectAsState()
    val listenRequest by vm.listenRequest.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }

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

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    JarvisCore(state, level, size = 220.dp, onClick = { talk() })
                    Text(
                        when (state) {
                            CoreState.IDLE -> "Нажмите на ядро и говорите"
                            CoreState.LISTENING -> partial.ifBlank { "Слушаю…" }
                            CoreState.THINKING -> "Думаю…"
                            CoreState.SPEAKING -> "Говорю… (нажмите, чтобы остановить)"
                        },
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

            if (chat.isEmpty() && hasKey) {
                item {
                    Text(
                        "Например: «Что у меня сегодня?», «Запиши тренировку: жим 60 на 8», " +
                            "«Напомни в 8 вечера купить молоко», «С чего начать эссе?»",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            items(chat) { line -> Bubble(line) }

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

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (chat.isNotEmpty()) {
                IconButton(onClick = { vm.clearChat() }) { Icon(Icons.Default.DeleteSweep, "Очистить") }
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                placeholder = { Text("Написать Jarvis") },
                maxLines = 4,
                modifier = Modifier.weight(1f)
            )
            if (input.isBlank()) {
                IconButton(onClick = { talk() }) { Icon(Icons.Default.Mic, "Говорить", tint = MaterialTheme.colorScheme.primary) }
            } else {
                IconButton(onClick = { vm.send(input); input = "" }) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Отправить", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun Bubble(line: JarvisViewModel.ChatLine) {
    val mine = line.fromUser
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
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
                Text("JARVIS", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                    color = if (line.isError) MaterialTheme.colorScheme.error else Cyan)
            }
            Text(line.text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
