package com.example.study.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.TaskStatus
import com.example.study.data.local.TaskType
import com.example.study.util.DateTimeFormatters
import kotlin.math.abs

/** Приятные цвета для предметов: один предмет — всегда один цвет. */
private val coursePalette = listOf(
    Color(0xFF7C8CFF), Color(0xFF4FD1C5), Color(0xFFF6AD55), Color(0xFFF687B3),
    Color(0xFF68D391), Color(0xFF63B3ED), Color(0xFFB794F4), Color(0xFFFC8181)
)

fun courseColor(courseName: String): Color =
    coursePalette[abs(courseName.trim().lowercase().hashCode()) % coursePalette.size]

fun importanceColor(importance: Int): Color = when (importance) {
    3 -> Color(0xFFFF6B6B)
    2 -> Color(0xFFFFB347)
    else -> Color(0xFF6BCB77)
}

/** «через 2 дн 5 ч», «через 40 мин», «просрочено на 1 дн». */
fun relativeDue(dueMs: Long, nowMs: Long): String {
    val diff = dueMs - nowMs
    val absMin = abs(diff) / 60_000L
    val days = absMin / (60 * 24)
    val hours = (absMin / 60) % 24
    val mins = absMin % 60
    val text = when {
        days > 0 -> if (hours > 0 && days < 3) "$days дн $hours ч" else "$days дн"
        hours > 0 -> "$hours ч ${mins} мин"
        else -> "$mins мин"
    }
    return if (diff >= 0) "через $text" else "просрочено на $text"
}

@Composable
fun SectionHeader(title: String, count: Int? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Карточка дедлайна: цветная полоска предмета, обратный отсчёт, галочка «сделано». */
@Composable
fun DeadlineCard(
    deadline: DeadlineEntity,
    nowMs: Long,
    onToggleDone: (Boolean) -> Unit,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val done = deadline.status == TaskStatus.DONE
    val stripe = courseColor(deadline.courseName)
    val overdue = !done && deadline.dueAtEpochMs < nowMs
    val soon = !done && deadline.dueAtEpochMs - nowMs in 0..48L * 3600_000L
    val dueColor = when {
        overdue -> MaterialTheme.colorScheme.error
        soon -> Color(0xFFFFB347)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(stripe)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = deadline.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(deadline.courseName, stripe, Modifier.weight(1f, fill = false))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(importanceColor(deadline.importance))
                    )
                }
                Text(
                    text = if (done) {
                        "Сделано"
                    } else {
                        "${DateTimeFormatters.formatDateTime(deadline.dueAtEpochMs)} · ${relativeDue(deadline.dueAtEpochMs, nowMs)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = dueColor
                )
            }
            Checkbox(
                checked = done,
                onCheckedChange = onToggleDone,
                colors = CheckboxDefaults.colors(checkedColor = stripe)
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null) {
                Spacer(Modifier.height(4.dp))
                action()
            }
        }
    }
}
