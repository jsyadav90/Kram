package com.offline.reminder

import android.content.Context
import androidx.work.*
import com.offline.reminder.data.ReminderDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.util.concurrent.TimeUnit

class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        val value = prefs.getInt("cleanup_value", 30)
        val unit = prefs.getString("cleanup_unit", "DAYS") ?: "DAYS"
        val cutoff = when (unit) {
            "MONTHS" -> LocalDate.now().minusMonths(value.toLong())
            "YEARS" -> LocalDate.now().minusYears(value.toLong())
            else -> LocalDate.now().minusDays(value.toLong())
        }.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        ReminderDatabase.get(applicationContext).reminderDao().deleteCompletedBefore(cutoff)
        Result.success()
    }

    companion object {
        private const val WORK_NAME = "completed_reminder_cleanup"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("completed_reminder_cleanup_now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<CleanupWorker>().build())
        }
    }
}
