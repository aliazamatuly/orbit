package com.example.study.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class StudyTypeConverters {
    @TypeConverter
    fun fromTaskStatus(value: TaskStatus): String = value.name

    @TypeConverter
    fun toTaskStatus(value: String): TaskStatus =
        runCatching { TaskStatus.valueOf(value) }.getOrDefault(TaskStatus.NOT_STARTED)

    @TypeConverter
    fun fromTaskType(value: TaskType): String = value.name

    @TypeConverter
    fun toTaskType(value: String): TaskType =
        runCatching { TaskType.valueOf(value) }.getOrDefault(TaskType.LAB)

    @TypeConverter
    fun fromWeekParity(value: WeekParity?): String? = value?.name

    @TypeConverter
    fun toWeekParity(value: String?): WeekParity? =
        value?.let { runCatching { WeekParity.valueOf(it) }.getOrNull() }

    @TypeConverter
    fun fromDeadlineSource(value: DeadlineSource): String = value.name

    @TypeConverter
    fun toDeadlineSource(value: String): DeadlineSource =
        runCatching { DeadlineSource.valueOf(value) }.getOrDefault(DeadlineSource.MANUAL)

    @TypeConverter
    fun fromPendingEmailStatus(value: PendingEmailStatus): String = value.name

    @TypeConverter
    fun toPendingEmailStatus(value: String): PendingEmailStatus =
        runCatching { PendingEmailStatus.valueOf(value) }.getOrDefault(PendingEmailStatus.PENDING)
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE schedule_items ADD COLUMN courseCode TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE schedule_items ADD COLUMN teacher TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE schedule_items ADD COLUMN weeks TEXT NOT NULL DEFAULT ''")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS app_settings_new (
                id INTEGER NOT NULL PRIMARY KEY,
                darkTheme INTEGER NOT NULL,
                currentWeekParity TEXT NOT NULL,
                referenceMondayEpochMs INTEGER NOT NULL,
                icalUrl TEXT NOT NULL,
                lastIcalSyncEpochMs INTEGER,
                lastSyncMessage TEXT NOT NULL,
                geminiModel TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO app_settings_new (
                id, darkTheme, currentWeekParity, referenceMondayEpochMs,
                icalUrl, lastIcalSyncEpochMs, lastSyncMessage, geminiModel
            )
            SELECT
                id,
                darkTheme,
                COALESCE(currentWeekParity, 'ODD'),
                COALESCE(referenceMondayEpochMs, 0),
                COALESCE(icalUrl, ''),
                lastIcalSyncEpochMs,
                COALESCE(lastSyncMessage, ''),
                COALESCE(geminiModel, 'gemini-flash-latest')
            FROM app_settings
            """.trimIndent()
        )
        db.execSQL("DROP TABLE app_settings")
        db.execSQL("ALTER TABLE app_settings_new RENAME TO app_settings")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `lectures` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`courseName` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`recordedAtEpochMs` INTEGER NOT NULL, " +
                "`durationSec` INTEGER NOT NULL, " +
                "`audioPath` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`transcript` TEXT NOT NULL, " +
                "`summary` TEXT NOT NULL, " +
                "`examFocus` TEXT NOT NULL, " +
                "`errorMessage` TEXT NOT NULL)"
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `grade_items` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`courseName` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`weightPercent` REAL NOT NULL, " +
                "`scorePercent` REAL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `focus_sessions` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`courseName` TEXT NOT NULL, " +
                "`startedAtEpochMs` INTEGER NOT NULL, " +
                "`minutes` INTEGER NOT NULL)"
        )
    }
}

@Database(
    entities = [
        CourseEntity::class,
        DeadlineEntity::class,
        ScheduleItemEntity::class,
        PendingEmailChangeEntity::class,
        AppSettingsEntity::class,
        LectureEntity::class,
        GradeItemEntity::class,
        FocusSessionEntity::class
    ],
    version = 6,
    exportSchema = false
)
@TypeConverters(StudyTypeConverters::class)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao

    companion object {
        fun build(context: Context): StudyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                StudyDatabase::class.java,
                "study_stage3.db"
            )
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
    }
}
