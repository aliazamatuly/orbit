package com.example.ali.budget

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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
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
import com.example.ali.AliApp
import com.example.ali.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

class BudgetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BudgetWidget()
}

/** Виджет на рабочий стол: сколько осталось на неделю и кнопка «Записать трату». */
class BudgetWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as AliApp
        val s = app.budget.summary()
        val rate = app.budget.config.value.rate
        provideContent { Content(context, s, rate) }
    }

    companion object {
        fun refresh(context: Context) {
            com.example.ali.widget.AliTodayWidget.refresh(context)
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val ids = GlanceAppWidgetManager(appContext).getGlanceIds(BudgetWidget::class.java)
                    ids.forEach { BudgetWidget().update(appContext, it) }
                }
            }
        }
    }
}

private val Bg = Color(0xFF1A1D24)
private val ButtonBg = Color(0xFF2D3340)
private val Green = Color(0xFF5FD99A)
private val Amber = Color(0xFFFFC46B)
private val Red = Color(0xFFFF6B6B)
private val Muted = Color(0xFFA2A9C4)

@Composable
private fun Content(context: Context, s: BudgetSummary, rate: Double) {
    val open = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_BUDGET)
    }
    val spend = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        action = MainActivity.ACTION_SPEND
    }
    val color = when {
        s.weekLeft < 0 -> Red
        s.weekLeft < s.weekLimit * 0.2 -> Amber
        else -> Green
    }
    val until = s.weekEnd.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru-RU")))
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Bg))
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(open)),
        verticalAlignment = Alignment.Top
    ) {
        Text("Неделя до $until", style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp))
        Text(
            BudgetMath.kztSigned(s.weekLeft),
            style = TextStyle(color = ColorProvider(color), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            if (s.weekLeft > 0) "≈ ${BudgetMath.kzt(s.perDayWeek)}/день · ${BudgetMath.rm(s.weekLeft, rate)}"
            else "лимит недели превышен",
            style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp)
        )
        Text(
            "На месяц: ${BudgetMath.kztSigned(s.poolLeft)}",
            style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp)
        )
        Spacer(GlanceModifier.height(8.dp))
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(ButtonBg))
                .cornerRadius(14.dp)
                .padding(vertical = 10.dp)
                .clickable(actionStartActivity(spend)),
            contentAlignment = Alignment.Center
        ) {
            Text("＋ Записать трату", style = TextStyle(color = ColorProvider(Amber), fontSize = 14.sp, fontWeight = FontWeight.Bold))
        }
    }
}
