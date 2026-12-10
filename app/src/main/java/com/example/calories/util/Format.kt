package com.example.calories.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ru = Locale("ru")
private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMMM", ru)
private val shortFmt = DateTimeFormatter.ofPattern("d MMM", ru)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", ru)

fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> day.format(dayFmt).replaceFirstChar { it.uppercase() }
    }
}

fun shortDate(day: LocalDate): String = day.format(shortFmt)

fun timeOf(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFmt)

/** 12.0 -> "12", 12.34 -> "12.3" */
fun Double.fmt1(): String {
    val r = (this * 10).roundToInt() / 10.0
    return if (abs(r - r.roundToInt()) < 0.05) r.roundToInt().toString() else String.format(Locale.US, "%.1f", r)
}

/** Число из поля ввода: принимает и запятую, и точку. */
fun String.toNumberOrNull(): Double? = trim().replace(',', '.').toDoubleOrNull()
