package com.offline.reminder

import android.app.Application

class ReminderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CleanupWorker.schedule(this)
        CleanupWorker.runNow(this)
    }
}
