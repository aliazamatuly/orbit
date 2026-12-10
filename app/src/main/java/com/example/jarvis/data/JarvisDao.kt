package com.example.jarvis.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface JarvisDao {

    // Напоминания
    @Query("SELECT * FROM reminders ORDER BY startMinutes")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders")
    suspend fun getReminders(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getReminder(id: Long): ReminderEntity?

    @Upsert
    suspend fun upsertReminder(r: ReminderEntity): Long

    @Delete
    suspend fun deleteReminder(r: ReminderEntity)

    @Query("SELECT COUNT(*) FROM reminders")
    suspend fun reminderCount(): Int

    // Будильники
    @Query("SELECT * FROM alarms ORDER BY timeMinutes")
    fun observeAlarms(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms")
    suspend fun getAlarms(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun getAlarm(id: Long): AlarmEntity?

    @Upsert
    suspend fun upsertAlarm(a: AlarmEntity): Long

    @Delete
    suspend fun deleteAlarm(a: AlarmEntity)

    // Зал
    @Query("SELECT * FROM exercises ORDER BY name COLLATE NOCASE")
    fun observeExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findExercise(name: String): ExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExercise(e: ExerciseEntity): Long

    @Insert
    suspend fun insertSets(sets: List<WorkoutSetEntity>)

    @Query("SELECT COALESCE(MAX(orderInDay), -1) FROM workout_sets WHERE epochDay = :day")
    suspend fun maxOrderInDay(day: Long): Int

    @Query(
        "SELECT s.id AS id, s.exerciseId AS exerciseId, e.name AS exerciseName, s.epochDay AS epochDay, " +
            "s.weightKg AS weightKg, s.reps AS reps, s.orderInDay AS orderInDay " +
            "FROM workout_sets s JOIN exercises e ON e.id = s.exerciseId " +
            "WHERE s.epochDay >= :fromDay ORDER BY s.epochDay DESC, s.orderInDay ASC, s.id ASC"
    )
    fun observeSetsSince(fromDay: Long): Flow<List<SetRow>>

    @Query(
        "SELECT s.id AS id, s.exerciseId AS exerciseId, e.name AS exerciseName, s.epochDay AS epochDay, " +
            "s.weightKg AS weightKg, s.reps AS reps, s.orderInDay AS orderInDay " +
            "FROM workout_sets s JOIN exercises e ON e.id = s.exerciseId " +
            "WHERE s.epochDay >= :fromDay ORDER BY s.epochDay DESC, s.orderInDay ASC, s.id ASC"
    )
    suspend fun getSetsSince(fromDay: Long): List<SetRow>

    @Query("SELECT * FROM notes ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recentNotes(limit: Int): List<NoteEntity>

    @Query("SELECT * FROM workout_sets WHERE exerciseId = :exerciseId ORDER BY epochDay ASC, orderInDay ASC")
    fun observeSetsForExercise(exerciseId: Long): Flow<List<WorkoutSetEntity>>

    @Query("SELECT MAX(epochDay) FROM workout_sets")
    suspend fun lastWorkoutDay(): Long?

    @Query("DELETE FROM workout_sets WHERE epochDay = :day AND exerciseId = :exerciseId")
    suspend fun deleteSetsOf(day: Long, exerciseId: Long)

    // Заметки
    @Query("SELECT * FROM notes ORDER BY createdAt DESC LIMIT 300")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Insert
    suspend fun insertNote(n: NoteEntity): Long

    @Delete
    suspend fun deleteNote(n: NoteEntity)

    // Главное дело дня
    @Query("SELECT * FROM focus WHERE epochDay = :day")
    fun observeFocus(day: Long): Flow<FocusEntity?>

    @Query("SELECT * FROM focus WHERE epochDay = :day")
    suspend fun getFocus(day: Long): FocusEntity?

    @Upsert
    suspend fun upsertFocus(f: FocusEntity)

    @Query("DELETE FROM focus WHERE epochDay = :day")
    suspend fun deleteFocus(day: Long)
}
