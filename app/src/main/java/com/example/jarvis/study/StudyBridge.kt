package com.example.jarvis.study

import android.content.Context
import com.example.ali.AliApp
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.TaskStatus
import com.example.study.util.DateTimeFormatters
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.ZoneId

/**
 * Учёба теперь живёт в том же приложении (вкладка «Учёба»), поэтому Jarvis читает
 * расписание и дедлайны напрямую из её базы, без ContentProvider и общих подписей.
 */
object StudyBridge {

    enum class Status(val text: String) {
        OK("Учёба в этом же приложении"),
        ERROR("Не удалось прочитать вкладку «Учёба»")
    }

    data class StudyClass(
        val title: String,
        val courseCode: String,
        val startMinutes: Int,
        val endMinutes: Int,
        val location: String
    )

    data class StudyDeadline(
        val title: String,
        val courseName: String,
        val dueAtMs: Long,
        val importance: Int,
        val status: String
    )

    private fun repo(context: Context) = (context.applicationContext as AliApp).container.studyRepository

    fun status(context: Context): Status = try {
        repo(context)
        Status.OK
    } catch (_: Exception) {
        Status.ERROR
    }

    fun todayClasses(context: Context): List<StudyClass> = try {
        val repo = repo(context)
        val nowMs = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate()
        runBlocking {
            val settings = repo.getSettingsOnce()
            val parity = DateTimeFormatters.weekParityForDate(
                targetDate = today,
                configuredCurrentWeekParity = settings.currentWeekParity,
                referenceMondayEpochMs = settings.referenceMondayEpochMs,
                nowEpochMs = nowMs
            )
            repo.getAllScheduleItemsOnce()
                .filter { it.dayOfWeek == today.dayOfWeek.value && (it.weekParity == null || it.weekParity == parity) }
                .map { StudyClass(it.title, it.courseCode, it.startMinutes, it.endMinutes, it.location) }
                .sortedBy { it.startMinutes }
        }
    } catch (_: Exception) {
        emptyList()
    }

    /** Несданные дедлайны, отсортированные по сроку. Просроченные тоже попадают. */
    fun upcomingDeadlines(context: Context): List<StudyDeadline> = try {
        val repo = repo(context)
        runBlocking {
            repo.getAllDeadlinesOnce()
                .filter { it.status != TaskStatus.DONE }
                .sortedWith(compareBy<DeadlineEntity> { it.dueAtEpochMs }.thenByDescending { it.importance })
                .map { StudyDeadline(it.title, it.courseName, it.dueAtEpochMs, it.importance, it.status.name) }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
