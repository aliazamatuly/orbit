package com.example.ali.digest

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.jarvis.ui.Amber
import com.example.jarvis.ui.SectionCard
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun openLink(c: Context, url: String) {
    if (!url.startsWith("http")) return
    runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun dayLabel(day: Long): String {
    val today = LocalDate.now().toEpochDay()
    return when (day) {
        today -> "сегодня"
        today - 1 -> "вчера"
        else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMMM", Locale("ru")))
    }
}

/** Короткая карточка на «Сегодня»: 3 строки, «Ещё», «Обновить». */
@Composable
fun DigestCard(openFull: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val ver by Digest.changed.collectAsState()
    val loading by Digest.loading.collectAsState()
    val latest = remember(ver) { Digest.latest(c) }
    val error = remember(ver) { Digest.lastError(c) }
    val today = LocalDate.now().toEpochDay()

    SectionCard("Дайджест" + (latest?.let { " · ${dayLabel(it.first)}" } ?: ""), icon = Icons.Default.Newspaper) {
        if (latest == null) {
            Text(
                "Каждое утро здесь будут 5–7 коротких новостей: Малайзия, Китай, ИИ, стажировки, скидки для студентов.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            latest.second.take(3).forEach { DigestLine(it, maxLines = 2) }
        }
        if (error != null && (latest == null || latest.first != today) && !loading) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (latest != null) TextButton(onClick = openFull) { Text("Ещё") }
            Row(Modifier.weight(1f)) {}
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else TextButton(onClick = { scope.launch { Digest.refresh(c) } }) {
                Text(if (latest?.first == today) "Обновить" else "Загрузить")
            }
        }
    }
}

@Composable
private fun DigestLine(it: DigestItem, maxLines: Int = Int.MAX_VALUE) {
    val c = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clickable(enabled = it.url.startsWith("http")) { openLink(c, it.url) }.padding(vertical = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(it.topic, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            if (it.forDad) Text("  · рассказать папе", style = MaterialTheme.typography.labelMedium, color = Amber)
        }
        Text(it.text, style = MaterialTheme.typography.bodyMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Полный экран: все дни, нажатие открывает статью. */
@Composable
fun DigestFullScreen(onClose: () -> Unit) {
    val c = LocalContext.current
    val ver by Digest.changed.collectAsState()
    val days = remember(ver) { Digest.days(c) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                    Text("Дайджест", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (days.isEmpty()) item { Text("Пока пусто. Нажми «Загрузить» на главном экране.") }
                    days.forEach { (day, items) ->
                        item(key = "h$day") {
                            Text(dayLabel(day).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 8.dp))
                        }
                        items(items, key = { "i$day${it.text.hashCode()}" }) { DigestLine(it) }
                    }
                    item { Text("Нажми на новость, чтобы открыть источник.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** Настройки дайджеста: темы и уведомление. */
@Composable
fun DigestSettingsCard() {
    val c = LocalContext.current
    var text by rememberSaveable { mutableStateOf(Digest.topics(c).joinToString("\n")) }
    var saved by remember { mutableStateOf(false) }
    var notify by remember { mutableStateOf(with(Digest) { c.digestNotify }) }
    SectionCard("Дайджест новостей", icon = Icons.Default.Newspaper) {
        Text("Темы, по одной на строку. Новости собираются каждое утро около 8:00.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.OutlinedTextField(
            value = text, onValueChange = { text = it.take(600); saved = false },
            modifier = Modifier.fillMaxWidth(), minLines = 3
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { Digest.setTopics(c, text.lines()); saved = true }) { Text(if (saved) "Сохранено" else "Сохранить темы") }
            TextButton(onClick = { text = DigestParser.DEFAULT_TOPICS.joinToString("\n"); Digest.setTopics(c, DigestParser.DEFAULT_TOPICS); saved = true }) { Text("По умолчанию") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Уведомление «Дайджест готов»", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            androidx.compose.material3.Switch(checked = notify, onCheckedChange = { notify = it; with(Digest) { c.digestNotify = it } })
        }
    }
}
