package com.example.study.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.ali.MainActivity
import com.example.ali.AliApp
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.TaskStatus
import com.example.study.util.DateTimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class StudyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StudyWidget()
}

object StudyWidgetUpdater {
    fun refreshAll(context: Context) {
        com.example.ali.widget.AliTodayWidget.refresh(context)
        CoroutineScope(Dispatchers.IO).launch {
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(StudyWidget::class.java)
            ids.forEach { id ->
                StudyWidget().update(context, id)
            }
        }
    }
}

class StudyWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? AliApp
        val now = System.currentTimeMillis()
        val horizon48h = now + 48L * 3600_000L

        val upcoming = app?.container?.studyRepository?.getAllDeadlinesOnce()
            ?.filter { it.status != TaskStatus.DONE }
            ?.sortedWith(compareBy<DeadlineEntity> { it.dueAtEpochMs }.thenByDescending { it.importance })
            ?.take(5)
            ?: emptyList()

        provideContent {
            StudyWidgetContent(
                context = context,
                items = upcoming,
                horizon48h = horizon48h
            )
        }
    }
}

@Composable
private fun StudyWidgetContent(
    context: Context,
    items: List<DeadlineEntity>,
    horizon48h: Long
) {
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_STUDY)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF1A1D24)))
            .clickable(actionStartActivity(openAppIntent))
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "Study · Ближайшие дедлайны",
            style = TextStyle(
                color = ColorProvider(Color(0xFF8B9CFF)),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(6.dp))

        if (items.isEmpty()) {
            Text(
                text = "Активных дедлайнов нет",
                style = TextStyle(color = ColorProvider(Color(0xFFC0C7D0)), fontSize = 12.sp)
            )
        } else {
            items.forEach { item ->
                val isUrgent = item.dueAtEpochMs <= horizon48h
                val titleColor = if (isUrgent) Color(0xFFFF8A80) else Color(0xFFE2E6EB)
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUrgent) "! " else "• ",
                        style = TextStyle(
                            color = ColorProvider(titleColor),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "${item.title} (${DateTimeFormatters.formatDate(item.dueAtEpochMs)})",
                        maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(titleColor),
                            fontSize = 12.sp,
                            fontWeight = if (isUrgent) FontWeight.Bold else FontWeight.Normal
                        )
                    )
                }
            }
        }
    }
}
