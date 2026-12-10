package com.example.calories.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Одна запись еды или напитка. day = LocalDate.toEpochDay(). */
@Entity(tableName = "food", indices = [Index("day")])
data class FoodEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Long,
    val createdAt: Long,
    val name: String,
    val grams: Double?,
    val kcal: Int,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val isDrink: Boolean = false,
    val note: String? = null
)

/** Выпитая вода (мл). */
@Entity(tableName = "water", indices = [Index("day")])
data class WaterEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Long,
    val createdAt: Long,
    val ml: Int
)

/** Вес, одна запись на день. */
@Entity(tableName = "weight")
data class WeightEntry(
    @PrimaryKey val day: Long,
    val kg: Double
)

/** Сумма за день (для графика). */
data class DayTotal(
    val day: Long,
    val kcal: Int,
    val protein: Double,
    val fat: Double,
    val carbs: Double
)
