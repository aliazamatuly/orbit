package com.example.calories.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CaloriesDao {

    // --- Еда ---
    @Query("SELECT * FROM food WHERE day = :day ORDER BY createdAt")
    fun foodsForDay(day: Long): Flow<List<FoodEntry>>

    @Insert
    suspend fun insertFood(entry: FoodEntry): Long

    @Update
    suspend fun updateFood(entry: FoodEntry)

    @Query("DELETE FROM food WHERE id = :id")
    suspend fun deleteFood(id: Long)

    /** Последние разные блюда (по названию) для быстрого повтора в одно нажатие. */
    @Query(
        "SELECT * FROM food WHERE id IN (SELECT MAX(id) FROM food GROUP BY LOWER(name)) " +
            "ORDER BY id DESC LIMIT :limit"
    )
    fun recentFoods(limit: Int): Flow<List<FoodEntry>>

    @Query(
        "SELECT day, SUM(kcal) AS kcal, SUM(protein) AS protein, SUM(fat) AS fat, SUM(carbs) AS carbs " +
            "FROM food WHERE day >= :fromDay GROUP BY day ORDER BY day"
    )
    fun dailyTotals(fromDay: Long): Flow<List<DayTotal>>

    // --- Вода ---
    @Query("SELECT COALESCE(SUM(ml), 0) FROM water WHERE day = :day")
    fun waterForDay(day: Long): Flow<Int>

    @Insert
    suspend fun insertWater(entry: WaterEntry): Long

    @Query("DELETE FROM water WHERE id = (SELECT MAX(id) FROM water WHERE day = :day)")
    suspend fun deleteLastWater(day: Long)

    // --- Вес ---
    @Query("SELECT * FROM weight ORDER BY day")
    fun weights(): Flow<List<WeightEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeight(entry: WeightEntry)

    @Query("DELETE FROM weight WHERE day = :day")
    suspend fun deleteWeight(day: Long)
}
