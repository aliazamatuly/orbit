package com.example.jarvis.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.jarvis.core.Days

enum class ReminderType(val label: String) {
    BEDTIME("Сон"),
    VITAMINS("Витамины"),
    WATER("Вода"),
    CHORE("Дела по дому"),
    STUDY("Учёба"),
    GYM("Зал"),
    CUSTOM("Другое");

    companion object {
        fun of(name: String): ReminderType = entries.firstOrNull { it.name == name } ?: CUSTOM
    }
}

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String = ReminderType.CUSTOM.name,
    val title: String,
    val message: String = "",
    /** Время первого срабатывания, минуты от полуночи. */
    val startMinutes: Int,
    val daysMask: Int = Days.ALL,
    /** Если больше 0 и задан endMinutes: повторять каждые N минут до endMinutes (например, вода). */
    val intervalMinutes: Int = 0,
    val endMinutes: Int? = null,
    /** Если больше 0: напоминать снова каждые N минут, пока не нажмёшь «Готово». */
    val nagMinutes: Int = 0,
    val nagMax: Int = 0,
    val enabled: Boolean = true,
    /** Разовое напоминание: конкретный день (LocalDate.toEpochDay). null = повторяется по дням недели. */
    val onceEpochDay: Long? = null
)

/** Тип напоминания. Вынесено из класса, чтобы Room не пытался сохранить это поле. */
val ReminderEntity.kind: ReminderType get() = ReminderType.of(type)

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timeMinutes: Int,
    val daysMask: Int = Days.WEEKDAYS,
    val label: String = "Подъём",
    val enabled: Boolean = true
)

@Entity(tableName = "exercises", indices = [Index(value = ["name"], unique = true)])
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(tableName = "workout_sets", indices = [Index("exerciseId"), Index("epochDay")])
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exerciseId: Long,
    val epochDay: Long,
    val weightKg: Double,
    val reps: Int,
    val orderInDay: Int,
    val createdAt: Long = System.currentTimeMillis()
)

/** Подход вместе с названием упражнения (результат JOIN). */
data class SetRow(
    val id: Long,
    val exerciseId: Long,
    val exerciseName: String,
    val epochDay: Long,
    val weightKg: Double,
    val reps: Int,
    val orderInDay: Int
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val text: String,
    val isDiary: Boolean = false
)

/** Одно главное дело на день и до трёх маленьких шагов. */
@Entity(tableName = "focus")
data class FocusEntity(
    @PrimaryKey val epochDay: Long,
    val title: String,
    /** Шаги через перевод строки. */
    val steps: String = "",
    val stepsDoneMask: Int = 0,
    val done: Boolean = false
)

val FocusEntity.stepList: List<String> get() = steps.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
fun FocusEntity.stepDone(i: Int): Boolean = stepsDoneMask and (1 shl i) != 0
