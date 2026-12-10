package com.example.ali.budget

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Одна трата. Сумма всегда хранится в тенге, исходная сумма и валюта для истории. */
@Entity(tableName = "expenses", indices = [Index("epochDay"), Index(value = ["extId"], unique = true)])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val amountKzt: Double,
    val category: String,
    val note: String = "",
    /** Сколько ввёл пользователь и в какой валюте ("KZT" или "MYR"). */
    val originalAmount: Double = amountKzt,
    val originalCurrency: String = "KZT",
    /** manual, bank (из выписки), jarvis (голосом), web (перенесено из веб-трекера). */
    val source: String = "manual",
    /** Внешний id, чтобы не задвоить траты при повторном импорте. */
    val extId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** Пополнение (деньги пришли), а не трата. */
    @ColumnInfo(defaultValue = "0") val isIncome: Boolean = false
)

/** Трата или пополнение из уведомления банка, которое ждёт «Записать» / «Не трата». */
@Entity(tableName = "pending_tx")
data class PendingTx(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val currency: String,
    val merchant: String,
    val isIncome: Boolean,
    val postedAt: Long,
    val pkg: String
)

@Dao
interface BudgetDao {
    @Query("SELECT * FROM expenses ORDER BY epochDay DESC, createdAt DESC")
    fun observeAll(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses ORDER BY epochDay DESC, createdAt DESC")
    suspend fun getAll(): List<Expense>

    @Query("SELECT * FROM expenses WHERE epochDay >= :fromDay ORDER BY epochDay DESC, createdAt DESC")
    suspend fun getSince(fromDay: Long): List<Expense>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: Expense): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<Expense>): List<Long>

    @Update
    suspend fun update(e: Expense)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM expenses")
    suspend fun count(): Int

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun get(id: Long): Expense?

    /** Для защиты от дублей: такая же сумма из уведомления за последние минуты. */
    @Query("SELECT COUNT(*) FROM expenses WHERE source = 'auto' AND createdAt >= :since AND originalAmount = :amount AND isIncome = :income")
    suspend fun recentAuto(since: Long, amount: Double, income: Boolean): Int

    @Query("SELECT * FROM pending_tx ORDER BY postedAt DESC")
    fun observePending(): Flow<List<PendingTx>>

    @Query("SELECT * FROM pending_tx WHERE id = :id")
    suspend fun getPending(id: Long): PendingTx?

    @Query("SELECT COUNT(*) FROM pending_tx WHERE postedAt >= :since AND amount = :amount AND isIncome = :income")
    suspend fun recentPending(since: Long, amount: Double, income: Boolean): Int

    @Insert
    suspend fun insertPending(p: PendingTx): Long

    @Query("DELETE FROM pending_tx WHERE id = :id")
    suspend fun deletePending(id: Long)
}

@Database(entities = [Expense::class, PendingTx::class], version = 2, exportSchema = false)
abstract class BudgetDatabase : RoomDatabase() {
    abstract fun dao(): BudgetDao

    companion object {
        /** 2: пополнения и траты из уведомлений банка. Старые траты остаются как были. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN isIncome INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS pending_tx (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "amount REAL NOT NULL, currency TEXT NOT NULL, merchant TEXT NOT NULL, " +
                        "isIncome INTEGER NOT NULL, postedAt INTEGER NOT NULL, pkg TEXT NOT NULL)"
                )
            }
        }

        @Volatile
        private var instance: BudgetDatabase? = null

        fun get(context: Context): BudgetDatabase =
            instance ?: synchronized(this) {
                instance ?: run {
                    copyBeforeUpgrade(context.applicationContext)
                    Room.databaseBuilder(context.applicationContext, BudgetDatabase::class.java, "budget.db")
                        .addMigrations(MIGRATION_1_2)
                        .build().also { instance = it }
                }
            }

        /** Один раз перед первым открытием новой версии: копия файлов как есть, на всякий случай. */
        private fun copyBeforeUpgrade(app: Context) {
            val p = app.getSharedPreferences("ali_backup", Context.MODE_PRIVATE)
            if (p.getBoolean("budget_pre_v2", false)) return
            runCatching {
                val src = app.getDatabasePath("budget.db")
                if (src.exists()) {
                    val dir = java.io.File(app.getExternalFilesDir(null) ?: app.filesDir, "backups/before-update-budget")
                    dir.mkdirs()
                    listOf("", "-wal", "-shm").forEach { s ->
                        val f = java.io.File(src.path + s)
                        if (f.exists()) f.copyTo(java.io.File(dir, "budget.db$s"), overwrite = true)
                    }
                }
            }
            p.edit().putBoolean("budget_pre_v2", true).apply()
        }
    }
}
