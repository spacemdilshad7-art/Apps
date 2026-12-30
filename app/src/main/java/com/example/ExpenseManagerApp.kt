package com.example

import android.app.Application
import com.example.data.db.AppDatabase
import com.example.data.prefs.PreferencesManager
import com.example.data.repository.ExpenseRepository
import com.example.notifications.ReminderHelper
import com.example.update.UpdateNotificationHelper

class AppContainer(application: Application) {
    val database: AppDatabase by lazy { AppDatabase.getInstance(application) }
    val repository: ExpenseRepository by lazy { ExpenseRepository(database) }
    val preferencesManager: PreferencesManager by lazy { PreferencesManager(application) }
}

class ExpenseManagerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderHelper.ensureChannel(this)
        UpdateNotificationHelper.ensureChannel(this)
    }
}
