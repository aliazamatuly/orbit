package com.example.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.jarvis.study.StudyBridge
import com.example.jarvis.summary.MorningSummary

/** Короткая сводка: максимум по 3 пункта в каждом разделе. */
@Composable
fun SummaryContent(s: MorningSummary, showMoneyAndFood: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(s.dateText.replaceFirstChar { it.uppercase() }, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (s.studyStatus != StudyBridge.Status.OK) {
            Text("Учёба: ${s.studyStatus.text}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        } else {
            Block("Пары", if (s.classes.isEmpty()) listOf("Сегодня пар нет") else s.classes.take(3) +
                (if (s.classes.size > 3) listOf("и ещё ${s.classes.size - 3}") else emptyList()))
            if (s.deadlines.isNotEmpty()) Block("Дедлайны на неделе", s.deadlines)
        }
        if (s.today.isNotEmpty()) Block("Ещё сегодня", s.today.map { it.replaceFirstChar { c -> c.uppercase() } })
        if (showMoneyAndFood) {
            s.foodLine?.let { Block("Еда", listOf(it)) }
            s.budgetLine?.let { Block("Бюджет", listOf(it)) }
        }
        Text(s.focusLine, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
private fun Block(title: String, lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
    }
}
