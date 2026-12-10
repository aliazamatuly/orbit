package com.example.study.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(
    tableName = "deadlines",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("courseId"),
        Index(value = ["externalUid"], unique = false)
    ]
)
data class DeadlineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val courseName: String,
    val courseId: Long? = null,
    val dueAtEpochMs: Long,
    val status: TaskStatus = TaskStatus.NOT_STARTED,
    val importance: Int = 2,
    val taskType: TaskType = TaskType.LAB,
    val notes: String = "",
    val completedAtEpochMs: Long? = null,
    val externalUid: String? = null,
    val source: DeadlineSource = DeadlineSource.MANUAL
)

@Entity(
    tableName = "schedule_items",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("courseId")]
)
data class ScheduleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val courseName: String,
    val courseId: Long? = null,
    val dayOfWeek: Int,
    val startMinutes: Int,
    val endMinutes: Int,
    val weekParity: WeekParity? = null,
    val location: String = "",
    val courseCode: String = "",
    val teacher: String = "",
    val weeks: String = ""
)

@Entity(tableName = "pending_email_changes")
data class PendingEmailChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dedupKey: String,
    val rawEmailText: String,
    val isReschedule: Boolean = false,
    val detectedCourse: String = "Общее",
    val detectedTitle: String = "",
    val detectedNewDateEpochMs: Long? = null,
    val summary: String = "",
    val targetDeadlineId: Long? = null,
    val status: PendingEmailStatus = PendingEmailStatus.PENDING,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val darkTheme: Boolean = true,
    val currentWeekParity: WeekParity = WeekParity.ODD,
    val referenceMondayEpochMs: Long = 0L,
    val icalUrl: String = "",
    val lastIcalSyncEpochMs: Long? = null,
    val lastSyncMessage: String = "",
    val geminiModel: String = "gemini-flash-latest"
)

/** Записанная лекция: аудио на телефоне + расшифровка и конспект от Gemini. */
@Entity(tableName = "lectures")
data class LectureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseName: String,
    val title: String,
    val recordedAtEpochMs: Long,
    val durationSec: Long = 0,
    val audioPath: String,
    /** RECORDING, RECORDED, PROCESSING, DONE, ERROR */
    val status: String = "RECORDING",
    val transcript: String = "",
    val summary: String = "",
    val examFocus: String = "",
    val errorMessage: String = ""
)

/** Элемент оценки предмета: квиз, мидтерм, проект… с весом и полученным баллом. */
@Entity(tableName = "grade_items")
data class GradeItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseName: String,
    val name: String,
    /** Вес в итоговой оценке, % (например 30.0) */
    val weightPercent: Double,
    /** Полученный результат в % (0–100) или null, если ещё не сдавал */
    val scorePercent: Double? = null
)

/** Завершённая (или прерванная) сессия «помидора». */
@Entity(tableName = "focus_sessions")
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseName: String,
    val startedAtEpochMs: Long,
    val minutes: Int
)
