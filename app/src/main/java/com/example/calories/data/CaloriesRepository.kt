package com.example.calories.data

import kotlinx.coroutines.flow.Flow

class CaloriesRepository(private val dao: CaloriesDao) {
    fun foodsForDay(day: Long): Flow<List<FoodEntry>> = dao.foodsForDay(day)
    fun recentFoods(limit: Int = 12): Flow<List<FoodEntry>> = dao.recentFoods(limit)
    fun dailyTotals(fromDay: Long): Flow<List<DayTotal>> = dao.dailyTotals(fromDay)
    fun waterForDay(day: Long): Flow<Int> = dao.waterForDay(day)
    fun weights(): Flow<List<WeightEntry>> = dao.weights()

    suspend fun addFood(entry: FoodEntry): Long = dao.insertFood(entry)
    suspend fun updateFood(entry: FoodEntry) = dao.updateFood(entry)
    suspend fun deleteFood(id: Long) = dao.deleteFood(id)

    suspend fun addWater(day: Long, ml: Int) =
        dao.insertWater(WaterEntry(day = day, createdAt = System.currentTimeMillis(), ml = ml))

    suspend fun removeLastWater(day: Long) = dao.deleteLastWater(day)

    suspend fun setWeight(day: Long, kg: Double) = dao.upsertWeight(WeightEntry(day, kg))
    suspend fun deleteWeight(day: Long) = dao.deleteWeight(day)
}
