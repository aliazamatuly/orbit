package com.example.calories

import android.app.Application
import com.example.calories.data.CaloriesDatabase
import com.example.calories.data.CaloriesRepository
import com.example.calories.data.SettingsStore
import com.example.calories.security.EncryptedSecretStore

class AppContainer(app: Application) {
    val database = CaloriesDatabase.create(app)
    val repository = CaloriesRepository(database.dao())
    val settings = SettingsStore(app)
    val secrets by lazy { EncryptedSecretStore(app) }
}
