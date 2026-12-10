package com.example.study.domain

import com.example.study.data.local.TaskType
import java.util.Locale

data class AutoClassificationResult(
    val importance: Int,
    val taskType: TaskType,
    val isUrgentSoon: Boolean,
    val reason: String
)

object AutoImportanceClassifier {

    fun classify(
        title: String,
        notes: String = "",
        dueAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): AutoClassificationResult {
        val text = "$title $notes".lowercase(Locale.ROOT)
        val hoursLeft = (dueAtEpochMs - nowEpochMs).toDouble() / (1000.0 * 60.0 * 60.0)
        val isUrgentSoon = hoursLeft <= 48.0

        val hasExam = listOf("exam", "midterm", "final", "экзам", "мидтерм", "файнал").any { it in text }
        val hasProject = listOf("project", "проект", "курсов").any { it in text }
        val hasQuiz = listOf("quiz", "тест", "квиз", "лаб", "lab").any { it in text }
        val hasRescheduleOrUrgent = listOf("перенос", "срочно", "urgent", "reschedule", "asap").any { it in text }

        val taskType = when {
            hasExam -> TaskType.EXAM
            hasProject -> TaskType.PROJECT
            hasQuiz -> TaskType.LAB
            else -> TaskType.LAB
        }

        var importance = when {
            hasExam -> 3
            hasProject -> 2
            hasQuiz -> 2
            else -> 1
        }

        if (hasRescheduleOrUrgent) {
            importance = maxOf(importance, 3)
        }
        if (hoursLeft <= 24.0) {
            importance = maxOf(importance, 3)
        } else if (hoursLeft <= 72.0) {
            importance = maxOf(importance, 2)
        }

        val reasons = mutableListOf<String>()
        if (hasExam) reasons += "ключевое слово экзамена/мидтерма"
        if (hasProject) reasons += "ключевое слово проекта"
        if (hasQuiz) reasons += "ключевое слово теста/лабы"
        if (hasRescheduleOrUrgent) reasons += "перенос/срочность"
        if (hoursLeft <= 48.0) reasons += "срок в пределах 48 ч"

        val explanation = if (reasons.isEmpty()) {
            "По умолчанию по сроку"
        } else {
            reasons.joinToString(", ")
        }

        return AutoClassificationResult(
            importance = importance.coerceIn(1, 3),
            taskType = taskType,
            isUrgentSoon = isUrgentSoon,
            reason = explanation
        )
    }
}
