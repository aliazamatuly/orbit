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
import androidx.glance.layout.Row
import androidx.glance.layout.width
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
private val Muted = Color(0xFFB9C0CC)
private val Fg = Color(0xFFF3F5F8)

@Composable
private fun Content(context: Context, s: BudgetSummary, rate: Double) {
    val open = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_BUDGET)
    }
    fun entry(action: String) = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        this.action = action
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
            .cornerRadius(16.dp)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(open))) {
            Text("Неделя до $until", style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp))
            Text(
                BudgetMath.kztSigned(s.weekLeft),
                style = TextStyle(color = ColorProvider(color), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            )
            Text(
                if (s.weekLeft > 0) "≈ ${BudgetMath.kzt(s.perDayWeek)} в день" else "лимит недели превышен",
                style = TextStyle(color = ColorProvider(Fg), fontSize = 13.sp)
            )
            Text(
                "На месяц: ${BudgetMath.kztSigned(s.poolLeft)}",
                style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp)
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth()) {
            WButton("− Трата", Amber, GlanceModifier.defaultWeight().clickable(actionStartActivity(entry(MainActivity.ACTION_SPEND))))
            Spacer(GlanceModifier.width(8.dp))
            WButton("+ Пополнение", Green, GlanceModifier.defaultWeight().clickable(actionStartActivity(entry(MainActivity.ACTION_INCOME))))
        }
    }
}

@Composable
private fun WButton(text: String, color: Color, modifier: GlanceModifier) {
    Box(
        modifier = modifier
            .background(ColorProvider(ButtonBg))
            .cornerRadius(12.dp)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, maxLines = 1, style = TextStyle(color = ColorProvider(color), fontSize = 13.sp, fontWeight = FontWeight.Bold))
    }
}
