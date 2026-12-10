package com.example.ali.hub

import android.content.Context
import com.example.ali.AliApp
import com.example.ali.budget.BudgetMath
import com.example.ali.budget.BudgetSummary
import com.example.jarvis.core.DueText
import com.example.jarvis.study.StudyBridge
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Срез данных всех вкладок для Jarvis: учёба, еда, бюджет. Всё лежит в одном приложении,
 * поэтому читается напрямую из баз, без мостов между приложениями.
 */
data class HubSnapshot(
    val nextDeadline: StudyBridge.StudyDeadline?,
    val deadlinesThisWeek: Int,
    val overdue: Int,
    val classesToday: Int,
    val kcalEaten: Int,
    val kcalGoal: Int,
    val proteinEaten: Int,
    val proteinGoal: Int,
    val waterMl: Int,
    val waterGoal: Int,
    val yesterdayKcal: Int,
    val budget: BudgetSummary,
    val rate: Double
) {
    val kcalLeft get() = kcalGoal - kcalEaten

    /** Строки для контекста Gemini (Jarvis видит их в каждом разговоре). */
    fun contextLines(): String = buildString {
        appendLine(
            "Еда сегодня: съедено $kcalEaten из $kcalGoal ккал, белок $proteinEaten из $proteinGoal г, вода $waterMl из $waterGoal мл. Вчера: $yesterdayKcal ккал."
        )
        val b = budget
        appendLine(
            "Бюджет (тенге, неделя пн–вс): потрачено ${BudgetMath.kzt(b.weekSpent)} из ${BudgetMath.kzt(b.weekLimit)}, " +
                "осталось ${BudgetMath.kztSigned(b.weekLeft)} до воскресенья (≈ ${BudgetMath.kzt(b.perDayWeek)} в день), сегодня потрачено ${BudgetMath.kzt(b.todaySpent)}. " +
                "Месячные деньги: осталось ${BudgetMath.kztSigned(b.poolLeft)} из ${BudgetMath.kzt(b.poolAmount)} до ${b.poolEnd}. Курс 1 RM = ${rate.roundToInt()} ₸."
        )
        if (b.byCategoryWeek.isNotEmpty()) {
            appendLine("Траты недели по категориям: " + b.byCategoryWeek.joinToString("; ") { "${it.first.label} ${BudgetMath.kzt(it.second)}" })
        }
    }

    /** Короткие строки для карточки «Всё сразу» и утренней сводки. */
    fun studyLine(): String = when {
        overdue > 0 -> "Просрочено: $overdue. " + (nextDeadline?.let { "${it.courseName} · ${it.title}" } ?: "")
        nextDeadline != null -> "${nextDeadline.courseName} · ${nextDeadline.title} — ${DueText.relative(nextDeadline.dueAtMs)}"
        else -> "Дедлайнов нет"
    }

    fun foodLine(): String =
        if (kcalLeft >= 0) "Осталось $kcalLeft ккал · белок $proteinEaten/$proteinGoal г"
        else "Перебор ${-kcalLeft} ккал · белок $proteinEaten/$proteinGoal г"

    fun budgetLine(): String =
        if (budget.weekLeft >= 0) "${BudgetMath.kzt(budget.weekLeft)} до воскресенья · ≈ ${BudgetMath.kzt(budget.perDayWeek)}/день"
        else "Неделя в минусе на ${BudgetMath.kzt(-budget.weekLeft)}"
}

object Hub {
    suspend fun snapshot(context: Context): HubSnapshot {
        val app = context.applicationContext as AliApp
        val now = System.currentTimeMillis()
        val deadlines = StudyBridge.upcomingDeadlines(context)
        val weekAhead = now + 7L * 24 * 3600 * 1000

        val today = LocalDate.now().toEpochDay()
        val food = app.caloriesContainer.repository
        val goals = app.caloriesContainer.settings.goals.value
        val eaten = runCatching { food.foodsForDay(today).first() }.getOrDefault(emptyList())
        val yesterday = runCatching { food.foodsForDay(today - 1).first() }.getOrDefault(emptyList())
        val water = runCatching { food.waterForDay(today).first() }.getOrDefault(0)

        return HubSnapshot(
            nextDeadline = deadlines.firstOrNull { it.dueAtMs >= now },
            deadlinesThisWeek = deadlines.count { it.dueAtMs in now..weekAhead },
            overdue = deadlines.count { it.dueAtMs < now },
            classesToday = StudyBridge.todayClasses(context).size,
            kcalEaten = eaten.sumOf { it.kcal },
            kcalGoal = goals.kcal,
            proteinEaten = eaten.sumOf { it.protein }.roundToInt(),
            proteinGoal = goals.protein,
            waterMl = water,
            waterGoal = goals.waterMl,
            yesterdayKcal = yesterday.sumOf { it.kcal },
            budget = app.budget.summary(),
            rate = app.budget.config.value.rate
        )
    }
}
