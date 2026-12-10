package com.example.study.di

import android.content.Context
import com.example.study.data.StudyRepository
import com.example.study.data.local.StudyDatabase
import com.example.study.security.EncryptedSecretStore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: StudyDatabase = StudyDatabase.build(appContext)
    private val secretStore: EncryptedSecretStore = EncryptedSecretStore(appContext)
    val studyRepository: StudyRepository = StudyRepository(appContext, database.studyDao(), secretStore)
}
