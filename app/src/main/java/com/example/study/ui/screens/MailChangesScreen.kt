package com.example.study.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.study.data.local.PendingEmailChangeEntity
import com.example.study.data.local.PendingEmailStatus
import com.example.study.outlook.OutlookNotificationListener
import com.example.study.util.DateTimeFormatters

@Composable
fun MailChangesScreen(
    items: List<PendingEmailChangeEntity>,
    isSyncing: Boolean,
    onAnalyze: (PendingEmailChangeEntity) -> Unit,
    onApply: (PendingEmailChangeEntity) -> Unit,
    onReject: (PendingEmailChangeEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listenerEnabled = OutlookNotificationListener.isNotificationAccessEnabled(context)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (listenerEnabled) "Доступ к уведомлениям Outlook включён" else "Доступ к уведомлениям не включён",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (listenerEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Сервис читает уведомления Outlook, отправляет в Gemini только текст письма и ждёт вашего подтверждения перед изменением дедлайна.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!listenerEnabled) {
                        OutlinedButton(
                            onClick = { OutlookNotificationListener.openNotificationAccessSettings(context) }
                        ) {
                            Text("Открыть доступ к уведомлениям")
                        }
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item {
                Text(
                    text = "Уведомлений из Outlook пока нет.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(items, key = { it.id }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${item.status.labelRu} · ${if (item.isReschedule) "Перенос" else "Уведомление"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(text = "Предмет: ${item.detectedCourse}", style = MaterialTheme.typography.bodyMedium)
                        Text(text = "Задача: ${item.detectedTitle}", style = MaterialTheme.typography.titleMedium)
                        if (item.detectedNewDateEpochMs != null) {
                            Text(
                                text = "Новая дата: ${DateTimeFormatters.formatDateTime(item.detectedNewDateEpochMs)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (item.summary.isNotBlank()) {
                            Text(text = item.summary, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            text = "Текст уведомления: ${item.rawEmailText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (item.status == PendingEmailStatus.PENDING) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onApply(item) },
                                    enabled = !isSyncing
                                ) {
                                    Text("Применить")
                                }
                                OutlinedButton(
                                    onClick = { onAnalyze(item) },
                                    enabled = !isSyncing
                                ) {
                                    Text("Разобрать Gemini")
                                }
                                OutlinedButton(
                                    onClick = { onReject(item) },
                                    enabled = !isSyncing
                                ) {
                                    Text("Отклонить")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
