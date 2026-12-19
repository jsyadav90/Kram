package com.offline.reminder

import android.app.Application
import android.content.SharedPreferences
import androidx.room.InvalidationTracker
import com.offline.reminder.backup.BackupPreferences
import com.offline.reminder.backup.BackupScheduler
import com.offline.reminder.data.ReminderDatabase

class ReminderApplication : Application() {
    private lateinit var backupObserver: InvalidationTracker.Observer
    private lateinit var backupPreferencesListener: SharedPreferences.OnSharedPreferenceChangeListener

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
        backupPreferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (BackupPreferences.containsBackupPreference(key)) {
                BackupScheduler.enqueueForChange(this)
            }
        }
        getSharedPreferences("reminder_settings", MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(backupPreferencesListener)
        BackupScheduler.refresh(this)
    }
}
