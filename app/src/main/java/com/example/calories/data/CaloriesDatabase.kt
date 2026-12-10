package com.example.calories.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [FoodEntry::class, WaterEntry::class, WeightEntry::class],
    version = 1,
    exportSchema = false
)
abstract class CaloriesDatabase : RoomDatabase() {
    abstract fun dao(): CaloriesDao

    companion object {
        fun create(context: Context): CaloriesDatabase =
            Room.databaseBuilder(context.applicationContext, CaloriesDatabase::class.java, "calories.db")
                .build()
    }
}
