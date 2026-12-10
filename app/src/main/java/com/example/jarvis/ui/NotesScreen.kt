package com.example.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.jarvis.data.NoteEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val noteDate = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru-RU"))

@Composable
fun NotesScreen(vm: JarvisViewModel, modifier: Modifier) {
    val notes by vm.notes.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var diary by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<NoteEntity?>(null) }
    val voice = rememberVoiceInput { heard -> text = if (text.isBlank()) heard else "$text $heard" }

    val shown = if (query.isBlank()) notes else notes.filter { it.text.contains(query.trim(), ignoreCase = true) }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionCard("Записать мысль", icon = Icons.Default.EditNote) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("Нажми на микрофон и говори") },
                    minLines = 3,
                    trailingIcon = { MicButton(voice) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = diary, onClick = { diary = !diary }, label = { Text("Дневник") })
                    Spacer(Modifier.weight(1f))
                    Button(enabled = text.isNotBlank(), onClick = {
                        vm.addNote(text, diary)
                        text = ""
                    }) { Text("Сохранить") }
                }
            }
        }
        if (notes.size > 5) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    placeholder = { Text("Поиск") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (notes.isEmpty()) {
            item { Text("Пока пусто. Записывай всё, что крутится в голове: так проще не забыть.",
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(shown, key = { it.id }) { n ->
            SectionCard {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Instant.ofEpochMilli(n.createdAt).atZone(ZoneId.systemDefault()).format(noteDate) +
                                if (n.isDiary) " · дневник" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (n.isDiary) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(n.text, style = MaterialTheme.typography.bodyLarge)
                    }
                    IconButton(onClick = { toDelete = n }) {
                        Icon(Icons.Default.Delete, "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    toDelete?.let { n ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Удалить запись?") },
            text = { Text(n.text.take(120)) },
            confirmButton = { TextButton(onClick = { vm.deleteNote(n); toDelete = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Отмена") } }
        )
    }
}
