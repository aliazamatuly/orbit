package com.example.jarvis.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.ali.ui.Accent
import com.example.ali.ui.AliTheme

val Cyan = Color(0xFF8AB4F8)
val Amber = Color(0xFFE8B86A)
val Rose = Color(0xFFFF7A90)
val Mint = Color(0xFF7BCB9A)

/** Jarvis использует общий дизайн ALI (бирюзовый акцент). */
@Composable
fun JarvisTheme(content: @Composable () -> Unit) = AliTheme(Accent.Jarvis, content)
