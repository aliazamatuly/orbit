package com.example.study.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {

    @Query("SELECT * FROM courses ORDER BY name ASC")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCourse(course: CourseEntity): Long

    @Query("SELECT * FROM courses WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun findCourseByName(name: String): CourseEntity?

    @Query("SELECT * FROM deadlines ORDER BY dueAtEpochMs ASC, importance DESC")
    fun observeDeadlines(): Flow<List<DeadlineEntity>>

    @Query("SELECT * FROM deadlines ORDER BY dueAtEpochMs ASC, importance DESC")
    suspend fun getAllDeadlinesOnce(): List<DeadlineEntity>

    @Query("SELECT * FROM deadlines WHERE id = :id LIMIT 1")
    suspend fun getDeadlineById(id: Long): DeadlineEntity?

    @Query("SELECT * FROM deadlines WHERE externalUid = :uid LIMIT 1")
    suspend fun findDeadlineByUid(uid: String): DeadlineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeadline(deadline: DeadlineEntity): Long

    @Update
    suspend fun updateDeadline(deadline: DeadlineEntity)

    @Delete
    suspend fun deleteDeadline(deadline: DeadlineEntity)

    @Query("DELETE FROM deadlines")
    suspend fun clearDeadlines()

    @Query("SELECT * FROM schedule_items ORDER BY dayOfWeek ASC, startMinutes ASC")
    fun observeScheduleItems(): Flow<List<ScheduleItemEntity>>

    @Query("SELECT * FROM schedule_items ORDER BY dayOfWeek ASC, startMinutes ASC")
    suspend fun getAllScheduleItemsOnce(): List<ScheduleItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduleItem(item: ScheduleItemEntity): Long

    @Update
    suspend fun updateScheduleItem(item: ScheduleItemEntity)

    @Delete
    suspend fun deleteScheduleItem(item: ScheduleItemEntity)

    @Query("DELETE FROM schedule_items")
    suspend fun clearScheduleItems()

    @Query("SELECT * FROM pending_email_changes ORDER BY createdAtEpochMs DESC")
    fun observePendingEmailChanges(): Flow<List<PendingEmailChangeEntity>>

    @Query("SELECT * FROM pending_email_changes WHERE status = 'PENDING' ORDER BY createdAtEpochMs DESC")
    suspend fun getPendingEmailChangesOnce(): List<PendingEmailChangeEntity>

    @Query("SELECT * FROM pending_email_changes WHERE dedupKey = :key LIMIT 1")
    suspend fun findEmailChangeByKey(key: String): PendingEmailChangeEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEmailChange(item: PendingEmailChangeEntity): Long

    @Update
    suspend fun updateEmailChange(item: PendingEmailChangeEntity)

    @Query("SELECT * FROM lectures ORDER BY recordedAtEpochMs DESC")
    fun observeLectures(): Flow<List<LectureEntity>>

    @Query("SELECT * FROM lectures ORDER BY recordedAtEpochMs DESC")
    suspend fun observeLecturesOnce(): List<LectureEntity>

    @Query("SELECT * FROM grade_items ORDER BY courseName ASC, id ASC")
    suspend fun getGradeItemsOnce(): List<GradeItemEntity>

    @Query("SELECT * FROM lectures WHERE id = :id LIMIT 1")
    suspend fun getLectureById(id: Long): LectureEntity?

    @Query("SELECT * FROM lectures WHERE recordedAtEpochMs = :startedAt LIMIT 1")
    suspend fun getLectureByStart(startedAt: Long): LectureEntity?

    @Insert
    suspend fun insertLecture(lecture: LectureEntity): Long

    @Update
    suspend fun updateLecture(lecture: LectureEntity)

    @Delete
    suspend fun deleteLecture(lecture: LectureEntity)

    @Query("SELECT * FROM grade_items ORDER BY courseName ASC, id ASC")
    fun observeGradeItems(): Flow<List<GradeItemEntity>>

    @Insert
    suspend fun insertGradeItem(item: GradeItemEntity): Long

    @Update
    suspend fun updateGradeItem(item: GradeItemEntity)

    @Delete
    suspend fun deleteGradeItem(item: GradeItemEntity)

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtEpochMs DESC")
    fun observeFocusSessions(): Flow<List<FocusSessionEntity>>

    @Insert
    suspend fun insertFocusSession(item: FocusSessionEntity): Long

    @Update
    suspend fun updateFocusSession(item: FocusSessionEntity)

    @Query("SELECT * FROM focus_sessions WHERE id = :id LIMIT 1")
    suspend fun getFocusSession(id: Long): FocusSessionEntity?

    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettingsOnce(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: AppSettingsEntity)
}
