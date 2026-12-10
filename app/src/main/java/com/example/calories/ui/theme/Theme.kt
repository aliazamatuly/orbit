package com.example.calories.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.ali.ui.Accent
import com.example.ali.ui.AliTheme

/** Цвета макронутриентов, одинаковые на всех экранах. */
object MacroColors {
    val Protein = Color(0xFF8B9CFF)
    val Fat = Color(0xFFF6AD55)
    val Carbs = Color(0xFF4FD1C5)
    val Water = Color(0xFF5DADE2)
}

/** Еда использует общий дизайн ALI (зелёный акцент). */
@Composable
fun CaloriesTheme(content: @Composable () -> Unit) = AliTheme(Accent.Food, content)
