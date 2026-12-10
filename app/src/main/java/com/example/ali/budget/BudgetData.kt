package com.example.ali.budget

import android.content.Context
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
    val createdAt: Long = System.currentTimeMillis()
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
}

@Database(entities = [Expense::class], version = 1, exportSchema = false)
abstract class BudgetDatabase : RoomDatabase() {
    abstract fun dao(): BudgetDao

    companion object {
        @Volatile
        private var instance: BudgetDatabase? = null

        fun get(context: Context): BudgetDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, BudgetDatabase::class.java, "budget.db")
                    .build().also { instance = it }
            }
    }
}
