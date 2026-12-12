package com.example.ali.backup

import android.content.Context
import androidx.room.RoomDatabase
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ali.AliApp
import com.example.ali.budget.BudgetDatabase
import com.example.ali.widget.AliTodayWidget
import com.example.jarvis.data.JarvisDatabase
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Резервная копия раз в день: все четыре базы и обычные настройки (без зашифрованных ключей)
 * в Android/data/com.example.ali/files/backups/ГГГГ-ММ-ДД. Хранятся последние 7 дней.
 */
object AliBackup {
    private const val KEEP_DAYS = 7
    private const val WORK = "ali_daily_backup"

    /** Обычные настройки. Файлы с ключами (…encrypted…, …secret…) сюда не попадают никогда. */
    private val PREFS = listOf(
        "settings", "nag", "alarm_stats", "alarm_session", "daylog",
        "calories_settings", "budget_settings", "study_prefs", "orbit_digest", "orbit_todo"
    )

    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun folder(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "backups")

    fun lastBackupMs(context: Context): Long =
        context.getSharedPreferences("ali_backup", Context.MODE_PRIVATE).getLong("last", 0L)

    /** Делает копию за сегодня (перезаписывает сегодняшнюю). Возвращает папку копии. */
    fun run(context: Context): File {
        val app = context.applicationContext as AliApp
        val dbs: List<Pair<String, RoomDatabase>> = listOf(
            "study_stage3.db" to app.container.database,
            "jarvis.db" to JarvisDatabase.get(app),
            "calories.db" to app.caloriesContainer.database,
            "budget.db" to BudgetDatabase.get(app)
        )
        val root = folder(app).apply { mkdirs() }
        val tmp = File(root, ".tmp").apply { deleteRecursively(); mkdirs() }
        File(tmp, "databases").mkdirs()
        File(tmp, "shared_prefs").mkdirs()

        for ((name, db) in dbs) {
            val sql = db.openHelper.writableDatabase
            // Переносим всё из журнала в основной файл, потом копируем, пока никто не пишет
            runCatching { sql.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() } }
            sql.beginTransaction()
            try {
                val src = app.getDatabasePath(name)
                src.copyTo(File(tmp, "databases/$name"), overwrite = true)
                val wal = File(src.path + "-wal")
                if (wal.exists() && wal.length() > 0) wal.copyTo(File(tmp, "databases/$name-wal"), overwrite = true)
            } finally {
                sql.endTransaction()
            }
        }
        val prefsDir = File(app.applicationInfo.dataDir, "shared_prefs")
        for (p in PREFS) {
            val f = File(prefsDir, "$p.xml")
            if (f.exists()) f.copyTo(File(tmp, "shared_prefs/$p.xml"), overwrite = true)
        }

        val dest = File(root, LocalDate.now().toString())
        dest.deleteRecursively()
        if (!tmp.renameTo(dest)) {
            tmp.copyRecursively(dest, overwrite = true)
            tmp.deleteRecursively()
        }
        root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            ?.sortedByDescending { it.name }
            ?.drop(KEEP_DAYS)
            ?.forEach { it.deleteRecursively() }

        app.getSharedPreferences("ali_backup", Context.MODE_PRIVATE).edit()
            .putLong("last", System.currentTimeMillis()).apply()
        return dest
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AliTodayWidget.refresh(applicationContext)
        return runCatching { AliBackup.run(applicationContext) }
            .fold({ Result.success() }, { if (runAttemptCount < 3) Result.retry() else Result.failure() })
    }
}
