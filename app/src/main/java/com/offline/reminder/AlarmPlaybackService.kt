package com.offline.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import com.offline.reminder.security.AppLockManager

class AlarmPlaybackService : Service() {
    private data class ActiveAlarm(
        val id: Long,
        val title: String,
        val description: String,
        val soundEnabled: Boolean,
        val vibrationEnabled: Boolean,
        val ringtoneUri: String?,
        val alarmType: String,
        val snoozeMinutes: Int,
        val snoozeCount: Int
    )

    private val activeAlarms = linkedMapOf<Long, ActiveAlarm>()
    private var ringtone: Ringtone? = null
    private var audioReminderId: Long? = null
    private var vibrator: Vibrator? = null
    private var isVibrating = false
    private var soundSilenced = false
    private var mediaSession: MediaSession? = null
    private var volumeProvider: VolumeProvider? = null
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val refreshMediaSession = object : Runnable {
        override fun run() {
            updateMediaSession()
            if (activeAlarms.isNotEmpty()) handler.postDelayed(this, MEDIA_SESSION_REFRESH_MS)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SILENCE -> {
                if (activeAlarms.isNotEmpty()) {
                    silenceActiveAlarms()
                } else stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                val id = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
                if (id >= 0L) removeAlarm(id) else removeAllAlarms()
                return START_NOT_STICKY
            }
        }

        val alarmIntent = intent ?: return START_NOT_STICKY
        val id = alarmIntent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (id < 0L) return START_NOT_STICKY

        if (id !in activeAlarms) {
            val preferences = getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            val alarm = ActiveAlarm(
                id = id,
                title = alarmIntent.getStringExtra("title") ?: "Reminder",
                description = alarmIntent.getStringExtra("description") ?: "",
                soundEnabled = alarmIntent.getBooleanExtra("sound_enabled", true),
                vibrationEnabled = alarmIntent.getBooleanExtra("vibration_enabled", true),
                ringtoneUri = alarmIntent.getStringExtra("ringtone_uri")?.takeIf {
                    alarmIntent.getStringExtra("alarm_type") == "LOUD_ALARM"
                } ?: if (alarmIntent.getStringExtra("alarm_type") == "LOUD_ALARM") {
                    preferences.getString("default_ringtone_uri", null)
                } else null,
                alarmType = alarmIntent.getStringExtra("alarm_type") ?: "LOUD_ALARM",
                snoozeMinutes = alarmIntent.getIntExtra("snooze_minutes", 10).coerceIn(1, 525600),
                snoozeCount = alarmIntent.getIntExtra("snooze_count", 0)
            )
            activeAlarms[id] = alarm
            val ringMinutes = preferences.getInt("alarm_ring_minutes", 5).coerceIn(1, 30)
            val ringUntil = System.currentTimeMillis() + ringMinutes * 60_000L
            AppPreferencesState.addRingingReminder(this, id, ringUntil)
            scheduleAutoSnooze(this, id, ringUntil)
            soundSilenced = false
        }

        updateForegroundNotification()
        startRingtoneIfNeeded()
        updateVibration()
        updateMediaSession()
        handler.removeCallbacks(refreshMediaSession)
        handler.postDelayed(refreshMediaSession, MEDIA_SESSION_REFRESH_MS)
        return START_NOT_STICKY
    }

    private fun startRingtoneIfNeeded() {
        if (soundSilenced || ringtone?.isPlaying == true) return
        val alarm = activeAlarms.values.firstOrNull { it.soundEnabled } ?: return
        val selected = alarm.ringtoneUri?.let { uri ->
            try {
                RingtoneManager.getRingtone(this, Uri.parse(uri))
            } catch (error: SecurityException) {
                Log.w(TAG, "Cannot open the selected alarm sound; using the system alarm sound", error)
                null
            } catch (error: IllegalArgumentException) {
                Log.w(TAG, "Invalid selected alarm sound; using the system alarm sound", error)
                null
            }
        }
        val soundType = if (alarm.alarmType == "LOUD_ALARM") {
            RingtoneManager.TYPE_ALARM
        } else {
            RingtoneManager.TYPE_NOTIFICATION
        }
        val fallback = RingtoneManager.getDefaultUri(soundType)?.let {
            RingtoneManager.getRingtone(this, it)
        }
        ringtone = selected ?: fallback
        audioReminderId = alarm.id
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ringtone?.isLooping = true
        }
        if (alarm.alarmType == "LOUD_ALARM" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ringtone?.volume = getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
                .getInt("alarm_volume", 100).coerceIn(0, 100) / 100f
        }
        ringtone?.play()
    }

    private fun stopRingtone() {
        ringtone?.stop()
        ringtone = null
        audioReminderId = null
    }

    private fun silenceActiveAlarms() {
        soundSilenced = true
        stopRingtone()
        vibrator?.cancel()
        isVibrating = false
        volumeProvider?.currentVolume = 0
    }

    private fun updateMediaSession() {
        if (activeAlarms.isEmpty()) {
            releaseMediaSession()
            return
        }
        val session = mediaSession ?: MediaSession(this, "MyTickReminder").also { created ->
            val provider = object : VolumeProvider(
                VOLUME_CONTROL_RELATIVE,
                MAX_REMOTE_VOLUME,
                MAX_REMOTE_VOLUME
            ) {
                override fun onAdjustVolume(direction: Int) {
                    if (direction != 0 && !audioManager.isMusicActive) {
                        handler.post {
                            if (activeAlarms.isNotEmpty()) silenceActiveAlarms()
                        }
                    }
                }
            }
            volumeProvider = provider
            created.setPlaybackToRemote(provider)
            created.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                    .setActions(PlaybackState.ACTION_PAUSE)
                    .build()
            )
            created.setCallback(object : MediaSession.Callback() {
                override fun onPause() {
                    if (!audioManager.isMusicActive) handler.post { silenceActiveAlarms() }
                }
            })
            mediaSession = created
        }
        val canHandleVolume = !audioManager.isMusicActive
        if (session.isActive != canHandleVolume) session.isActive = canHandleVolume
        if (canHandleVolume && soundSilenced) volumeProvider?.currentVolume = 0
        else if (canHandleVolume) volumeProvider?.currentVolume = MAX_REMOTE_VOLUME
    }

    private fun releaseMediaSession() {
        handler.removeCallbacks(refreshMediaSession)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        volumeProvider = null
    }

    private fun updateVibration() {
        val shouldVibrate = !soundSilenced && activeAlarms.values.any { it.vibrationEnabled }
        if (shouldVibrate && !isVibrating) {
            vibrator = getSystemService(Vibrator::class.java)
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 300), 0))
            isVibrating = true
        } else if (!shouldVibrate && isVibrating) {
            vibrator?.cancel()
            isVibrating = false
        }
    }

    private fun removeAlarm(id: Long) {
        cancelAutoSnooze(this, id)
        activeAlarms.remove(id)
        AppPreferencesState.removeRingingReminder(this, id)
        if (audioReminderId == id) {
            stopRingtone()
            soundSilenced = false
        }
        updateVibration()
        if (activeAlarms.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            releaseMediaSession()
            stopSelf()
        } else {
            startRingtoneIfNeeded()
            updateForegroundNotification()
        }
    }

    private fun removeAllAlarms() {
        activeAlarms.keys.toList().forEach { cancelAutoSnooze(this, it) }
        activeAlarms.keys.toList().forEach { AppPreferencesState.removeRingingReminder(this, it) }
        activeAlarms.clear()
        stopRingtone()
        vibrator?.cancel()
        isVibrating = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        releaseMediaSession()
        stopSelf()
    }

    private fun updateForegroundNotification() {
        if (activeAlarms.isEmpty()) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Active reminders", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        val alarms = activeAlarms.values.toList()
        val first = alarms.first()
        val alarmScreenIntent = Intent(this, AlarmActivity::class.java).apply {
            putExtra(EXTRA_REMINDER_ID, first.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val preferences = getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        val contentIntent = if (preferences.getString("notification_behavior", "ALARM_SCREEN") == "APP") {
            Intent(this, MainActivity::class.java).apply {
                putExtra("open_home_from_notification", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        } else {
            alarmScreenIntent
        }
        val contentPending = PendingIntent.getActivity(
            this, REQUEST_OPEN_ALARMS, contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hideReminderDetails = AppLockManager.isEnabled(this)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(
                if (hideReminderDetails) "MyTick"
                else if (alarms.size == 1) first.title else "${alarms.size} reminders are ringing"
            )
            .setContentText(
                if (hideReminderDetails) "Reminder is due"
                else if (alarms.size == 1) first.description.ifBlank { "Reminder is due" }
                else alarms.joinToString { it.title }
            )
            .setCategory(
                if (alarms.any { it.alarmType == "LOUD_ALARM" }) {
                    NotificationCompat.CATEGORY_ALARM
                } else {
                    NotificationCompat.CATEGORY_REMINDER
                }
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentPending)

        if (hideReminderDetails) {
            builder
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                        .setContentTitle("MyTick")
                        .setContentText("Reminder is due")
                        .build()
                )
        }

        if (alarms.size == 1) {
            val onlyAlarm = first
            if (onlyAlarm.snoozeCount < getSnoozeLimit()) {
                val snoozeActionIntent = Intent(alarmScreenIntent).apply {
                    putExtra("snooze_minutes", onlyAlarm.snoozeMinutes)
                    putExtra("snooze_count", onlyAlarm.snoozeCount)
                    putExtra("alarm_type", onlyAlarm.alarmType)
                    putExtra("show_snooze", true)
                }
                val snoozePending = PendingIntent.getActivity(
                    this, requestCode(onlyAlarm.id, REQUEST_SNOOZE_OFFSET),
                    snoozeActionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(android.R.drawable.ic_media_pause, "Snooze", snoozePending)
            }
            val stopPending = PendingIntent.getBroadcast(
                this, requestCode(onlyAlarm.id, REQUEST_STOP_OFFSET),
                Intent(this, StopReceiver::class.java).apply {
                    putExtra(EXTRA_REMINDER_ID, onlyAlarm.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_delete, "Stop", stopPending)
        }

        startForeground(NOTIFICATION_ID, builder.build())
    }

    private fun getSnoozeLimit(): Int =
        getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            .getInt("snooze_limit", 5).coerceAtLeast(1)

    override fun onDestroy() {
        stopRingtone()
        vibrator?.cancel()
        isVibrating = false
        releaseMediaSession()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "AlarmPlaybackService"
        private const val CHANNEL_ID = "active_reminders_v2"
        private const val NOTIFICATION_ID = 9001
        private const val REQUEST_OPEN_ALARMS = 9002
        private const val REQUEST_TIMEOUT_OFFSET = 700000
        private const val REQUEST_SNOOZE_OFFSET = 500000
        private const val REQUEST_STOP_OFFSET = 400000
        private const val MEDIA_SESSION_REFRESH_MS = 500L
        private const val MAX_REMOTE_VOLUME = 100
        private const val EXTRA_REMINDER_ID = "reminder_id"
        const val ACTION_STOP = "com.offline.reminder.action.STOP_ALARM"
        const val ACTION_SILENCE = "com.offline.reminder.action.SILENCE_ALARM"

        fun stop(context: Context, reminderId: Long) {
            val intent = Intent(context, AlarmPlaybackService::class.java).setAction(ACTION_STOP)
            intent.putExtra(EXTRA_REMINDER_ID, reminderId)
            context.startService(intent)
        }

        fun silence(context: Context, reminderId: Long) {
            context.startService(
                Intent(context, AlarmPlaybackService::class.java)
                    .setAction(ACTION_SILENCE)
                    .putExtra(EXTRA_REMINDER_ID, reminderId)
            )
        }

        fun scheduleAutoSnooze(context: Context, reminderId: Long, at: Long) {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            val pending = timeoutPendingIntent(context, reminderId) ?: return
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }

        fun cancelAutoSnooze(context: Context, reminderId: Long) {
            val pending = timeoutPendingIntent(
                context, reminderId,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            context.getSystemService(AlarmManager::class.java).cancel(pending)
            pending.cancel()
        }

        private fun timeoutPendingIntent(
            context: Context,
            reminderId: Long,
            flags: Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ): PendingIntent? {
            val intent = Intent(context, SnoozeReceiver::class.java).apply {
                action = "com.offline.reminder.action.AUTO_SNOOZE.$reminderId"
                putExtra(EXTRA_REMINDER_ID, reminderId)
                putExtra("automatic", true)
                data = Uri.parse("reminder://auto-snooze/$reminderId")
            }
            return PendingIntent.getBroadcast(context, requestCode(reminderId, REQUEST_TIMEOUT_OFFSET), intent, flags)
        }

        private fun requestCode(id: Long, offset: Int) = id.hashCode() + offset
    }
}
