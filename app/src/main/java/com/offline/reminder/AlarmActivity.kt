package com.offline.reminder

import android.os.Bundle
import android.os.Build
import android.media.AudioManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.offline.reminder.data.ReminderDatabase
import com.offline.reminder.data.ReminderEntity
import com.offline.reminder.security.AppLockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import kotlin.math.roundToInt
import java.time.format.DateTimeFormatter

class AlarmActivity : ComponentActivity() {
    private var reminderId = -1L
    private var alarmTitle = "Reminder"
    private var alarmDescription = ""

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isVolumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        val musicIsActive = getSystemService(AudioManager::class.java).isMusicActive
        if (AppPreferencesState.ringingReminderIds.isNotEmpty() && isVolumeKey && !musicIsActive) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                AlarmPlaybackService.silence(this, AppPreferencesState.ringingReminderIds.first())
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppPreferencesState.refreshRingingReminders(this)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        reminderId = intent.getLongExtra("reminder_id", -1)
        val id = reminderId
        val hideReminderDetails = AppLockManager.isEnabled(this)
        alarmTitle = if (hideReminderDetails) "Reminder" else intent.getStringExtra("title") ?: "Reminder"
        alarmDescription = if (hideReminderDetails) "" else intent.getStringExtra("description") ?: ""
        val dueAt = intent.getLongExtra("due_at", -1L).takeIf { it > 0L }
        val priority = if (hideReminderDetails) "DEFAULT" else intent.getStringExtra("priority") ?: "DEFAULT"
        val defaultSnoozeMinutes = intent.getIntExtra("snooze_minutes", 10).coerceIn(1, 525600)
        val snoozeCount = intent.getIntExtra("snooze_count", 0)
        val snoozeLimit = getSharedPreferences("reminder_settings", MODE_PRIVATE)
            .getInt("snooze_limit", intent.getIntExtra("snooze_limit", 5))
            .let { if (it < 1) 5 else it }
        val showSnoozeInitially = intent.getBooleanExtra("show_snooze", false)
        val preferences = getSharedPreferences("reminder_settings", MODE_PRIVATE)
        val systemDark = resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        ThemeManager.initialize(this, systemDark)
        AppPreferencesState.use24Hour.value = preferences.getBoolean("24h", false)
        AppPreferencesState.datePattern.value = preferences.getString("date_pattern", "MMM d, yyyy") ?: "MMM d, yyyy"
        AppPreferencesState.startOfWeek.intValue = preferences.getInt("start_of_week", java.time.DayOfWeek.SUNDAY.value)
        val use24Hour = AppPreferencesState.use24Hour.value
        if (showSnoozeInitially && id in AppPreferencesState.ringingReminderIds) {
            AlarmPlaybackService.silence(this, id)
        }
        setContent {
            OfflineReminderTheme {
                var activeReminders by remember { mutableStateOf<List<ReminderEntity>>(emptyList()) }
                var initialLoadComplete by remember { mutableStateOf(false) }
                val ringingIds = AppPreferencesState.ringingReminderIds.toList()
                LaunchedEffect(id, ringingIds) {
                    if (ringingIds.isEmpty() && initialLoadComplete) {
                        activeReminders = emptyList()
                        finish()
                    } else {
                        val ids = if (showSnoozeInitially) listOf(id) else if (ringingIds.isEmpty()) listOf(id) else ringingIds
                        val loadedReminders = withContext(Dispatchers.IO) {
                            val dao = ReminderDatabase.get(this@AlarmActivity).reminderDao()
                            ids.mapNotNull { dao.getById(it) }.filter { !it.completed }
                        }
                        activeReminders = if (hideReminderDetails) {
                            loadedReminders.map { it.copy(title = "Reminder", description = "", dueAt = null, priority = "DEFAULT") }
                        } else {
                            loadedReminders
                        }
                        initialLoadComplete = true
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    if (activeReminders.size > 1) {
                        MultiAlarmScreen(
                            reminders = activeReminders,
                            snoozeLimit = snoozeLimit,
                            use24Hour = use24Hour,
                            onSnoozeOptions = { reminderId ->
                                AlarmPlaybackService.silence(this, reminderId)
                            },
                            onSnoozeUntil = { reminder, until -> snoozeReminder(reminder.id, until) },
                            onStop = { reminder -> stopReminder(reminder.id, closeWhenDone = false) }
                        )
                    } else {
                        val reminder = activeReminders.firstOrNull()
                        val selectedReminderId = reminder?.id ?: id
                        AlarmScreen(
                            alarmTitle,
                            alarmDescription,
                            priority,
                            if (hideReminderDetails) null else dueAt,
                            reminder,
                            reminder?.snoozeCount ?: snoozeCount,
                            snoozeLimit,
                            reminder?.snoozeMinutes ?: defaultSnoozeMinutes,
                            use24Hour,
                            showSnoozeInitially,
                            onSnoozeOptions = { AlarmPlaybackService.silence(this, selectedReminderId) },
                            onCancelSnooze = { if (showSnoozeInitially) finish() },
                            onStop = { stopReminder(selectedReminderId, closeWhenDone = true) },
                            onSnoozeUntil = { until -> snoozeReminder(selectedReminderId, until) }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun snoozeReminder(id: Long, until: Long) {
        sendBroadcast(android.content.Intent(this, SnoozeReceiver::class.java).apply {
            putExtra("reminder_id", id)
            putExtra("snooze_until", until)
        })
        AlarmPlaybackService.stop(this, id)
        if (intent.getBooleanExtra("show_snooze", false) ||
            AppPreferencesState.ringingReminderIds.size <= 1
        ) finish()
    }

    private fun stopReminder(id: Long, closeWhenDone: Boolean) {
        CoroutineScope(SupervisorJob()).launch(Dispatchers.IO) {
            val dao = ReminderDatabase.get(this@AlarmActivity).reminderDao()
            val currentReminder = dao.getById(id)
            val now = System.currentTimeMillis()
            if (currentReminder?.recurrenceType == "NONE") {
                dao.setCompleted(id, true, now, now)
                ReminderScheduler.cancel(this@AlarmActivity, id)
            } else if (currentReminder != null) {
                val updated = ReminderRepository(dao).completeOccurrence(currentReminder)
                ReminderScheduler.cancel(this@AlarmActivity, id)
                if (!updated.completed) ReminderScheduler.schedule(this@AlarmActivity, updated)
            }
            AlarmPlaybackService.stop(this@AlarmActivity, id)
            if (closeWhenDone) withContext(Dispatchers.Main) { finish() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}

@Composable
private fun AlarmScreen(title: String, description: String, priority: String, dueAt: Long?, reminder: ReminderEntity?, snoozeCount: Int, snoozeLimit: Int, defaultSnoozeMinutes: Int, use24Hour: Boolean, showSnoozeInitially: Boolean, onSnoozeOptions: () -> Unit, onCancelSnooze: () -> Unit, onStop: () -> Unit, onSnoozeUntil: (Long) -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val dragOffset = remember { Animatable(0f) }
    val arrowOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val shownDueAt = if (reminder != null) reminder.dueAt else dueAt
    val effectiveSnoozeCount = reminder?.snoozeCount ?: snoozeCount
    val canSnooze = effectiveSnoozeCount < snoozeLimit
    var showSnooze by remember(showSnoozeInitially, canSnooze) {
        mutableStateOf(showSnoozeInitially && canSnooze)
    }
    val shownTitle = reminder?.title ?: title
    val shownDescription = reminder?.description ?: description
    val shownPriority = reminder?.priority ?: priority
    val priorityName = when (shownPriority.uppercase()) {
        "HIGH" -> "High"
        "LOW" -> "Low"
        else -> "Medium"
    }

    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(1000) } }
    LaunchedEffect(Unit) {
        while (true) {
            arrowOffset.animateTo(-8f, tween(450))
            arrowOffset.animateTo(0f, tween(450))
            delay(180)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(28.dp))
                Surface(
                    Modifier.size(112.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Notifications,
                            contentDescription = "Reminder alarm",
                            modifier = Modifier.size(58.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    shownTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                val occurrenceAt = reminder?.snoozedUntil ?: reminder?.scheduledAt
                Text(
                    occurrenceAt?.let(::formatReminderDateTime)
                        ?: now.format(DateTimeFormatter.ofPattern("EEE, MMM d · ${if (use24Hour) "HH:mm" else "h:mm a"}")),
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (shownDescription.isNotBlank()) {
                    Text(
                        shownDescription,
                        Modifier.fillMaxWidth().padding(top = 18.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                Surface(
                    Modifier.padding(top = 18.dp),
                    color = priorityColor(shownPriority).copy(alpha = 0.13f),
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp), tint = priorityColor(shownPriority))
                        Text(priorityName, color = priorityColor(shownPriority), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (effectiveSnoozeCount > 0) {
                    Text(
                        "Snoozed $effectiveSnoozeCount of $snoozeLimit times",
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                shownDueAt?.let { due ->
                    Text(
                        "Due: ${formatReminderDateTime(due)}",
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(28.dp))
                Button(
                    onClick = { if (canSnooze) { onSnoozeOptions(); showSnooze = true } },
                    Modifier.fillMaxWidth().height(68.dp),
                    enabled = canSnooze,
                    shape = RoundedCornerShape(40.dp)
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Snooze", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                if (!canSnooze) {
                    Text(
                        "Snooze limit reached",
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
            Surface(
                Modifier.fillMaxWidth().height(116.dp)
                    .offset { IntOffset(0, dragOffset.value.roundToInt()) }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (dragOffset.value < -95f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onStop()
                                    }
                                    dragOffset.animateTo(0f, spring())
                                }
                            },
                            onVerticalDrag = { _, delta ->
                                scope.launch { dragOffset.snapTo((dragOffset.value + delta).coerceIn(-180f, 80f)) }
                            }
                        )
                    },
                shape = RoundedCornerShape(24.dp),
                color = appElevatedSurfaceColor()
            ) {
                Column(
                    Modifier.fillMaxSize().padding(bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        modifier = Modifier.size(34.dp).offset(y = arrowOffset.value.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        modifier = Modifier.size(34.dp).offset(y = (arrowOffset.value - 8f).dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    )
                    Text(
                        if (dragOffset.value < -95f) "Release to stop" else "Swipe up to stop",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showSnooze) {
        SnoozeDialog(
            dueAt = shownDueAt,
            defaultSnoozeMinutes = defaultSnoozeMinutes,
            use24Hour = use24Hour,
            onSnoozeUntil = { until -> showSnooze = false; onSnoozeUntil(until) },
            onCancel = { showSnooze = false; onCancelSnooze() }
        )
    }
}

@Composable
private fun MultiAlarmScreen(
    reminders: List<ReminderEntity>,
    snoozeLimit: Int,
    use24Hour: Boolean,
    onSnoozeOptions: (Long) -> Unit,
    onSnoozeUntil: (ReminderEntity, Long) -> Unit,
    onStop: (ReminderEntity) -> Unit
) {
    var snoozingReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            "${reminders.size} reminders are ringing",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.error
        )
        Text(
            "Handle each reminder separately.",
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(reminders, key = { it.id }) { reminder ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(reminder.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (reminder.description.isNotBlank()) {
                            Text(
                                reminder.description,
                                Modifier.padding(top = 6.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            "Priority: ${reminder.priority.lowercase().replaceFirstChar { it.uppercase() }}",
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Snoozed ${reminder.snoozeCount} of $snoozeLimit times",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    onSnoozeOptions(reminder.id)
                                    snoozingReminder = reminder
                                },
                                enabled = reminder.snoozeCount < snoozeLimit,
                                modifier = Modifier.weight(1f)
                            ) { Text("Snooze") }
                            OutlinedButton(
                                onClick = { onStop(reminder) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Stop") }
                        }
                    }
                }
            }
        }
    }

    snoozingReminder?.let { reminder ->
        SnoozeDialog(
            dueAt = reminder.dueAt,
            defaultSnoozeMinutes = reminder.snoozeMinutes,
            use24Hour = use24Hour,
            onSnoozeUntil = { until ->
                snoozingReminder = null
                onSnoozeUntil(reminder, until)
            },
            onCancel = { snoozingReminder = null }
        )
    }
}

@Composable
private fun SnoozeDialog(
    dueAt: Long?,
    defaultSnoozeMinutes: Int,
    use24Hour: Boolean,
    onSnoozeUntil: (Long) -> Unit,
    onCancel: () -> Unit
) {
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val initialSnoozeMinutes = defaultSnoozeMinutes.coerceIn(1, 525600)
    val quickPresetMinutes = setOf(5, 10, 15, 30, 60)
    var selectedMinutes by remember { mutableIntStateOf(initialSnoozeMinutes) }
    var customValue by remember {
        mutableStateOf(
            if (initialSnoozeMinutes in quickPresetMinutes) "15" else initialSnoozeMinutes.toString()
        )
    }
    var customUnit by remember { mutableStateOf("Minutes") }
    var customSelected by remember { mutableStateOf(initialSnoozeMinutes !in quickPresetMinutes) }
    var selectionError by remember { mutableStateOf(false) }
    var showDueWarning by remember { mutableStateOf(false) }
    var showCustomUnits by remember { mutableStateOf(false) }
    var pendingSnoozeUntil by remember { mutableStateOf<Long?>(null) }
    val unitFactor = when (customUnit) {
        "Hours" -> 60
        "Days" -> 1440
        "Weeks" -> 10080
        else -> 1
    }
    val customMinutes = customValue.toIntOrNull()
        ?.takeIf { it in 1..525600 / unitFactor }
        ?.times(unitFactor)
    val selectedDuration = if (customSelected) customMinutes else selectedMinutes
    val selectedNextAlarm = selectedDuration?.let { currentTime + it * 60_000L }
    val snoozeAt = selectedNextAlarm?.let {
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), java.time.ZoneId.systemDefault())
    }
    LaunchedEffect(Unit) {
        while (true) {
            currentTime = System.currentTimeMillis()
            delay(1000)
        }
    }

    fun confirmSnooze() {
        val duration = if (customSelected) customMinutes else selectedMinutes
        if (duration == null) {
            selectionError = true
        } else {
            val snoozeUntil = System.currentTimeMillis() + duration * 60_000L
            if (dueAt != null && snoozeUntil > dueAt) {
                pendingSnoozeUntil = snoozeUntil
                showDueWarning = true
            } else {
                onSnoozeUntil(snoozeUntil)
            }
        }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppPopupSurface(
            Modifier.fillMaxWidth(0.90f).widthIn(max = 420.dp),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 680.dp).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Snooze reminder",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close snooze dialog")
                    }
                }

                val quickOptions = listOf(
                    listOf(5 to "5 Min", 10 to "10 Min", 15 to "15 Min"),
                    listOf(30 to "30 Min", 60 to "1 Hour")
                )
                quickOptions.forEach { rowOptions ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowOptions.forEach { (minutes, label) ->
                            val onSelect = {
                                selectedMinutes = minutes
                                customSelected = false
                                selectionError = false
                            }
                            if (selectedMinutes == minutes && !customSelected) {
                                Button(
                                    onClick = onSelect,
                                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.AccessTime, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(label, maxLines = 1)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onSelect,
                                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Icon(Icons.Default.AccessTime, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(label, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customValue,
                        onValueChange = { value ->
                            customValue = value.filter(Char::isDigit).take(6)
                            customSelected = true
                            selectionError = false
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        leadingIcon = { Icon(Icons.Default.AccessTime, contentDescription = null) },
                        placeholder = { Text("15") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                        )
                    )
                    Box {
                        OutlinedButton(
                            onClick = { showCustomUnits = true },
                            modifier = Modifier.height(52.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(if (customUnit == "Minutes") "Min" else customUnit)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose duration unit")
                        }
                        ThemedDropdownMenu(
                            expanded = showCustomUnits,
                            onDismissRequest = { showCustomUnits = false },
                            modifier = Modifier.widthIn(min = 120.dp).heightIn(max = 240.dp)
                        ) {
                            val units = listOf("Minutes", "Hours", "Days", "Weeks")
                            units.forEachIndexed { index, unit ->
                                val icon = when (unit) {
                                    "Minutes" -> Icons.Default.AccessTime
                                    "Hours" -> Icons.Default.Schedule
                                    "Days" -> Icons.Default.CalendarToday
                                    else -> Icons.Default.DateRange
                                }
                                StyledDropdownMenuItem(
                                    label = unit,
                                    selected = customUnit == unit,
                                    onClick = {
                                        customUnit = unit
                                        customSelected = true
                                        selectionError = false
                                        showCustomUnits = false
                                    },
                                    icon = icon
                                )
                                if (index < units.lastIndex) StyledDropdownDivider()
                            }
                        }
                    }
                }

                if (selectionError) {
                    Text(
                        "Enter a valid snooze duration.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Surface(
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            snoozeAt?.format(
                                DateTimeFormatter.ofPattern(
                                    if (use24Hour) "EEE, MMM d · HH:mm" else "EEE, MMM d · h:mm a"
                                )
                            )?.let { "Next alarm: $it" } ?: "Enter a valid duration to preview",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) { Text("Cancel") }
                    Button(
                        onClick = ::confirmSnooze,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) { Text("Snooze") }
                }
            }
        }
    }

    if (showDueWarning) {
        AppAlertDialog(
            onDismissRequest = { showDueWarning = false },
            title = { Text("Snooze past due date?") },
            text = { Text("The selected alarm time is later than this reminder's due date.") },
            confirmButton = {
                TextButton(onClick = {
                    showDueWarning = false
                    pendingSnoozeUntil?.let(onSnoozeUntil)
                }) { Text("Snooze anyway") }
            },
            dismissButton = { TextButton(onClick = { showDueWarning = false }) { Text("Change time") } }
        )
    }
}
