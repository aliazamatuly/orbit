package com.example.ali.widget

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
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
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
import com.example.ali.budget.BudgetMath
import com.example.ali.hub.Hub
import com.example.ali.hub.HubSnapshot
import com.example.jarvis.core.DueText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AliTodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AliTodayWidget()
}

/** Виджет «ALI: сегодня»: бюджет недели, калории и ближайший дедлайн. Нажатие открывает нужный раздел. */
class AliTodayWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val h = runCatching { Hub.snapshot(context) }.getOrNull()
        provideContent { Content(context, h) }
    }

    companion object {
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val ids = GlanceAppWidgetManager(appContext).getGlanceIds(AliTodayWidget::class.java)
                    ids.forEach { AliTodayWidget().update(appContext, it) }
                }
            }
        }
    }
}

private val Bg = Color(0xFF1A1D24)
private val Fg = Color(0xFFF3F5F8)
private val Muted = Color(0xFFB9C0CC)
private val Bad = Color(0xFFFF6B6B)

private fun open(context: Context, section: String) = Intent(context, MainActivity::class.java).apply {
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    putExtra(MainActivity.EXTRA_SECTION, section)
    // разные data, чтобы у каждой строки был свой PendingIntent
    data = android.net.Uri.parse("ali://widget/$section")
}

@Composable
private fun Content(context: Context, h: HubSnapshot?) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Bg))
            .cornerRadius(16.dp)
            .padding(12.dp)
    ) {
        if (h == null) {
            Text("Orbit", style = TextStyle(color = ColorProvider(Muted), fontSize = 13.sp))
            return@Column
        }
        val b = h.budget
        Line(
            context, MainActivity.SECTION_BUDGET, "Бюджет",
            if (b.weekLeft >= 0) "${BudgetMath.kzt(b.weekLeft)} · ≈ ${BudgetMath.kzt(b.perDayWeek)}/день"
            else "минус ${BudgetMath.kzt(-b.weekLeft)}",
            if (b.weekLeft < 0) Bad else Fg
        )
        Spacer(GlanceModifier.height(8.dp))
        Line(
            context, MainActivity.SECTION_FOOD, "Еда",
            if (h.kcalLeft >= 0) "осталось ${h.kcalLeft} ккал" else "перебор ${-h.kcalLeft} ккал",
            if (h.kcalLeft < 0) Bad else Fg
        )
        Spacer(GlanceModifier.height(8.dp))
        val d = h.nextDeadline
        Line(
            context, MainActivity.SECTION_STUDY, "Учёба",
            when {
                h.overdue > 0 -> "просрочено: ${h.overdue}"
                d != null -> "${d.title} — ${DueText.relative(d.dueAtMs)}"
                else -> "дедлайнов нет"
            },
            if (h.overdue > 0) Bad else Fg
        )
    }
}

@Composable
private fun Line(context: Context, section: String, title: String, value: String, color: Color) {
    Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(open(context, section)))) {
        Text(title, style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp))
        Text(value, maxLines = 1, style = TextStyle(color = ColorProvider(color), fontSize = 15.sp, fontWeight = FontWeight.Medium))
    }
}
