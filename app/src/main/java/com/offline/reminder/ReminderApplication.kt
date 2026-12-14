package com.offline.reminder

import android.app.Application
import androidx.room.InvalidationTracker
import com.offline.reminder.backup.BackupScheduler
import com.offline.reminder.data.ReminderDatabase

class ReminderApplication : Application() {
    private lateinit var backupObserver: InvalidationTracker.Observer

    override fun onCreate() {
        super.onCreate()
        CleanupWorker.schedule(this)
        CleanupWorker.runNow(this)
        backupObserver = object : InvalidationTracker.Observer("reminders") {
            override fun onInvalidated(tables: Set<String>) {
                BackupScheduler.enqueueForChange(this@ReminderApplication)
            }
        }
        ReminderDatabase.get(this).invalidationTracker.addObserver(backupObserver)
        BackupScheduler.refresh(this)
    }
}
