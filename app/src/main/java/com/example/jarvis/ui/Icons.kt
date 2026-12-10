package com.example.jarvis.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.jarvis.data.ReminderType

fun ReminderType.icon(): ImageVector = when (this) {
    ReminderType.BEDTIME -> Icons.Default.Bedtime
    ReminderType.VITAMINS -> Icons.Default.Medication
    ReminderType.WATER -> Icons.Default.WaterDrop
    ReminderType.CHORE -> Icons.Default.CleaningServices
    ReminderType.STUDY -> Icons.Default.School
    ReminderType.GYM -> Icons.Default.FitnessCenter
    ReminderType.CUSTOM -> Icons.Default.NotificationsActive
}

fun ReminderType.color(): Color = when (this) {
    ReminderType.BEDTIME -> Color(0xFF9C8CFF)
    ReminderType.VITAMINS -> Rose
    ReminderType.WATER -> Color(0xFF5AB8FF)
    ReminderType.CHORE -> Amber
    ReminderType.STUDY -> Cyan
    ReminderType.GYM -> Mint
    ReminderType.CUSTOM -> Color(0xFFB0BCD4)
}
