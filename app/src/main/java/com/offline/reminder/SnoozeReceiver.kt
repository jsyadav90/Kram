package com.offline.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.offline.reminder.data.ReminderDatabase
import com.offline.reminder.data.ReminderEntity
import kotlinx.coroutines.*

internal fun automaticSnoozeTime(reminder: ReminderEntity, snoozeLimit: Int, now: Long): Long? {
    if (!reminder.active || reminder.completed || reminder.snoozeCount >= snoozeLimit) return null
    return now + reminder.snoozeMinutes.coerceIn(1, 525600) * 60_000L
}

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("reminder_id", -1)
        if (id < 0L) return
        val automatic = intent.getBooleanExtra("automatic", false)
        val pending = goAsync()
        CoroutineScope(SupervisorJob()).launch(Dispatchers.IO) {
            try {
                if (automatic) {
                    if (!AppPreferencesState.hasRingingReminder(context, id)) return@launch
                    val ringUntil = AppPreferencesState.ringingUntil(context, id)
                    if (ringUntil > System.currentTimeMillis()) {
                        AlarmPlaybackService.scheduleAutoSnooze(context, id, ringUntil)
                        return@launch
                    }
                }
                val dao = ReminderDatabase.get(context).reminderDao()
                val reminder = dao.getById(id) ?: run {
                    if (automatic) AlarmPlaybackService.stop(context, id)
                    return@launch
                }
                val prefs = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
                val limit = prefs.getInt("snooze_limit", 5).let { if (it < 1) 5 else it }
                if (!reminder.active || reminder.completed) {
                    AlarmPlaybackService.stop(context, id)
                    return@launch
                }
                val now = System.currentTimeMillis()
                val automaticUntil = if (automatic) automaticSnoozeTime(reminder, limit, now) else null
                if (automatic && automaticUntil == null) {
                    AlarmPlaybackService.stop(context, id)
                    return@launch
                }
                if (!automatic && reminder.snoozeCount >= limit) return@launch
                val minutes = if (automatic) reminder.snoozeMinutes
                    else intent.getIntExtra("snooze_minutes", reminder.snoozeMinutes)
                val requestedUntil = intent.getLongExtra("snooze_until", -1L)
                val until = automaticUntil ?: if (requestedUntil > now) requestedUntil
                    else now + minutes.coerceIn(1, 525600) * 60_000L
                val count = reminder.snoozeCount + 1
                dao.snooze(id, until, count, now)
                context.getSystemService(Context.NOTIFICATION_SERVICE)?.let { service ->
                    (service as android.app.NotificationManager).cancel(id.toInt())
                    (service as android.app.NotificationManager).cancel(id.toInt() + 600000)
                }
                AlarmPlaybackService.cancelAutoSnooze(context, id)
                AlarmPlaybackService.stop(context, id)
                ReminderScheduler.schedule(context, reminder.copy(snoozedUntil = until, snoozeCount = count))
            } finally { pending.finish() }
        }
    }
}
