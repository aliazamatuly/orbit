package com.example.calories.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.ali.AliApp
import com.example.ali.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

class CaloriesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CaloriesWidget()
}

object CaloriesWidgetUpdater {
    fun refreshAll(context: Context) {
        com.example.ali.widget.AliTodayWidget.refresh(context)
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val ids = GlanceAppWidgetManager(appContext).getGlanceIds(CaloriesWidget::class.java)
                ids.forEach { CaloriesWidget().update(appContext, it) }
            }
        }
    }
}

private data class WidgetData(
    val kcalLeft: Int,
    val proteinLeft: Int,
    val water: Int,
    val waterGoal: Int
)

class CaloriesWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as AliApp
        val repo = app.caloriesContainer.repository
        val goals = app.caloriesContainer.settings.goals.value
        val today = LocalDate.now().toEpochDay()
        val foods = repo.foodsForDay(today).first()
        val water = repo.waterForDay(today).first()
        val data = WidgetData(
            kcalLeft = goals.kcal - foods.sumOf { it.kcal },
            proteinLeft = (goals.protein - foods.sumOf { it.protein }).roundToInt(),
            water = water,
            waterGoal = goals.waterMl
        )
        provideContent { WidgetContent(context, data) }
    }
}

/** Кнопка «+250 мл» прямо на виджете. */
class AddWaterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as AliApp
        app.caloriesContainer.repository.addWater(LocalDate.now().toEpochDay(), 250)
        CaloriesWidget().update(context, glanceId)
    }
}

private val Bg = Color(0xFF1A1D24)
private val ButtonBg = Color(0xFF2D3340)
private val Green = Color(0xFF5FD99A)
private val Red = Color(0xFFFF6B6B)
private val Muted = Color(0xFFA9AECB)
private val Blue = Color(0xFF5DADE2)

@Composable
private fun WidgetContent(context: Context, d: WidgetData) {
    val openApp = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_FOOD)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openCamera = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        action = MainActivity.ACTION_CAMERA
    }
    val over = d.kcalLeft < 0

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Bg))
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(openApp)),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = if (over) "+${-d.kcalLeft} ккал сверх" else "${d.kcalLeft} ккал осталось",
            style = TextStyle(color = ColorProvider(if (over) Red else Green), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            text = (if (d.proteinLeft > 0) "Белка ещё ${d.proteinLeft} г" else "Белок выполнен ✓") +
                " · вода ${d.water}/${d.waterGoal}",
            style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp)
        )
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WidgetButton("Сфоткать еду", Green, GlanceModifier.defaultWeight().clickable(actionStartActivity(openCamera)))
            Spacer(GlanceModifier.width(8.dp))
            WidgetButton("Вода +250", Blue, GlanceModifier.clickable(actionRunCallback<AddWaterAction>()))
        }
    }
}

@Composable
private fun WidgetButton(label: String, color: Color, modifier: GlanceModifier) {
    Box(
        modifier = modifier
            .background(ColorProvider(ButtonBg))
            .cornerRadius(14.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TextStyle(color = ColorProvider(color), fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}

