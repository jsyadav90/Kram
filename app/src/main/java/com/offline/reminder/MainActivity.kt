package com.offline.reminder

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.offline.reminder.data.*
import com.offline.reminder.backup.BackupInstallFlow
import com.offline.reminder.backup.BackupRestoreSettings
import com.offline.reminder.security.AppLockManager
import com.offline.reminder.security.AppLockSettingsPage
import com.offline.reminder.security.AppLockSettingsPasswordDialog
import com.offline.reminder.security.AppLockSession
import com.offline.reminder.security.AppLockUnlockScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

@Suppress("DEPRECATION")
private fun Intent.pickedRingtoneUri(): Uri? = if (Build.VERSION.SDK_INT >= 33) {
    getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
} else {
    getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
}

private const val OPEN_ADD_REMINDER_EXTRA = "open_add_reminder"

private fun requestAddReminderShortcut(context: Context): String {
    val shortcutManager = context.getSystemService(ShortcutManager::class.java)
    if (!shortcutManager.isRequestPinShortcutSupported) {
        return "This home screen doesn't support pinned shortcuts."
    }

    val shortcutIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        addCategory(Intent.CATEGORY_LAUNCHER)
        putExtra(OPEN_ADD_REMINDER_EXTRA, true)
        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val shortcut = ShortcutInfo.Builder(context, "add_reminder")
        .setShortLabel("+ Reminder")
        .setLongLabel("Add a new reminder")
        .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(shortcutIntent)
        .build()

    return if (shortcutManager.requestPinShortcut(shortcut, null)) {
        "Confirm the shortcut request on your home screen."
    } else {
        "The shortcut couldn't be added. Please try again."
    }
}

object AppPreferencesState {
    const val RINGING_REMINDER_IDS_KEY = "ringing_reminder_ids"
    private const val RINGING_UNTIL_PREFIX = "ringing_until_"
    private val ringingLock = Any()
    val darkMode = mutableStateOf(false)
    val use24Hour = mutableStateOf(false)
    val openDetailsId = mutableLongStateOf(-1L)
    val openHomeFromNotification = mutableStateOf(false)
    val openAddReminder = mutableStateOf(false)
    val ringingReminderIds = mutableStateListOf<Long>()
    val datePattern = mutableStateOf("MMM d, yyyy")
    val startOfWeek = mutableIntStateOf(DayOfWeek.SUNDAY.value)

    fun refreshRingingReminders(context: Context) {
        synchronized(ringingLock) {
            val preferences = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            val stored = preferences.getStringSet(RINGING_REMINDER_IDS_KEY, emptySet()).orEmpty()
            val active = stored.mapNotNull(String::toLongOrNull).distinct()
            val editor = preferences.edit().putStringSet(RINGING_REMINDER_IDS_KEY, active.map(Long::toString).toSet())
            editor.apply()
            ringingReminderIds.clear()
            ringingReminderIds.addAll(active)
        }
    }

    fun addRingingReminder(context: Context, reminderId: Long, until: Long) {
        synchronized(ringingLock) {
            val preferences = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            val active = preferences.getStringSet(RINGING_REMINDER_IDS_KEY, emptySet()).orEmpty().toMutableSet()
            active.add(reminderId.toString())
            preferences.edit()
                .putStringSet(RINGING_REMINDER_IDS_KEY, active)
                .putLong(ringingUntilKey(reminderId), until)
                .apply()
            if (reminderId !in ringingReminderIds) ringingReminderIds.add(reminderId)
        }
    }

    fun removeRingingReminder(context: Context, reminderId: Long) {
        synchronized(ringingLock) {
            val preferences = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            val active = preferences.getStringSet(RINGING_REMINDER_IDS_KEY, emptySet()).orEmpty().toMutableSet()
            active.remove(reminderId.toString())
            preferences.edit()
                .putStringSet(RINGING_REMINDER_IDS_KEY, active)
                .remove(ringingUntilKey(reminderId))
                .apply()
            ringingReminderIds.remove(reminderId)
        }
    }

    fun hasRingingReminder(context: Context, reminderId: Long): Boolean {
        val preferences = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        return reminderId.toString() in preferences.getStringSet(RINGING_REMINDER_IDS_KEY, emptySet()).orEmpty()
    }

    fun ringingUntil(context: Context, reminderId: Long): Long =
        context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            .getLong(ringingUntilKey(reminderId), 0L)

    private fun ringingUntilKey(reminderId: Long) = "$RINGING_UNTIL_PREFIX$reminderId"
}

class MainActivity : FragmentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        prefs.edit().remove("font_scale").apply()
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        if (!prefs.contains("restore_onboarding_decision") &&
            packageInfo.firstInstallTime < packageInfo.lastUpdateTime
        ) {
            prefs.edit().putString("restore_onboarding_decision", "EXISTING_INSTALLATION").apply()
        }
        AppPreferencesState.darkMode.value = prefs.getBoolean("dark", false)
        AppPreferencesState.use24Hour.value = prefs.getBoolean("24h", false)
        AppPreferencesState.datePattern.value = prefs.getString("date_pattern", "MMM d, yyyy") ?: "MMM d, yyyy"
        AppPreferencesState.startOfWeek.intValue = prefs.getInt("start_of_week", DayOfWeek.SUNDAY.value)
        AppPreferencesState.refreshRingingReminders(this)
        AppPreferencesState.openDetailsId.longValue = intent.getLongExtra("open_details_id", -1L)
        AppPreferencesState.openHomeFromNotification.value = intent.getBooleanExtra("open_home_from_notification", false)
        AppPreferencesState.openAddReminder.value = intent.getBooleanExtra(OPEN_ADD_REMINDER_EXTRA, false)
        AppLockSession.initialize(this)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { OfflineReminderTheme { AppLockGate { AppContent() } } }
    }

    override fun onStop() {
        if (!isChangingConfigurations) AppLockSession.onStop(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AppPreferencesState.openDetailsId.longValue = intent.getLongExtra("open_details_id", -1L)
        AppPreferencesState.openHomeFromNotification.value = intent.getBooleanExtra("open_home_from_notification", false)
        AppPreferencesState.openAddReminder.value = intent.getBooleanExtra(OPEN_ADD_REMINDER_EXTRA, false)
    }

    override fun onResume() {
        super.onResume()
        AppLockSession.onResume(this)
        lifecycleScope.launch(Dispatchers.IO) {
            ReminderDatabase.get(this@MainActivity).reminderDao().getActive().forEach { reminder ->
                ReminderScheduler.schedule(this@MainActivity, reminder)
            }
        }
    }
}

class ReminderViewModel(context: Context) : ViewModel() {
    private val repository = ReminderRepository(ReminderDatabase.get(context).reminderDao())
    val reminders = repository.observeAll()
    val searchQuery = MutableStateFlow("")

    fun save(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        val exactAllowed = ReminderScheduler.ensureExactAlarmPermission(context)
        repository.save(reminder)
        if (exactAllowed) ReminderScheduler.schedule(context, reminder)
    }
    fun update(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        val exactAllowed = ReminderScheduler.ensureExactAlarmPermission(context)
        ReminderScheduler.cancel(context, reminder.id)
        repository.update(reminder)
        if (exactAllowed) ReminderScheduler.schedule(context, reminder)
    }
    fun delete(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        ReminderScheduler.cancel(context, reminder.id)
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.cancel(reminder.id.toInt())
        notifications.cancel(reminder.id.toInt() + 600000)
        AlarmPlaybackService.stop(context, reminder.id)
        repository.delete(reminder)
    }
    fun skipOccurrence(reminder: ReminderEntity, occurrenceMillis: Long, context: Context) = viewModelScope.launch {
        val isCurrentOccurrence = occurrenceMillis == reminder.scheduledAt
        if (isCurrentOccurrence) {
            ReminderScheduler.cancel(context, reminder.id)
            val notifications = context.getSystemService(NotificationManager::class.java)
            notifications.cancel(reminder.id.toInt())
            notifications.cancel(reminder.id.toInt() + 600000)
            AlarmPlaybackService.stop(context, reminder.id)
        }
        val updated = repository.skipOccurrence(reminder, occurrenceMillis)
        if (isCurrentOccurrence && updated?.active == true) ReminderScheduler.schedule(context, updated)
    }
    fun complete(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        if (reminder.completed) {
            repository.complete(reminder.id, false)
            val reactivated = reminder.copy(completed = false, completedAt = null, active = true, snoozedUntil = null, snoozeCount = 0)
            if (ReminderScheduler.ensureExactAlarmPermission(context)) ReminderScheduler.schedule(context, reactivated)
        } else if (reminder.recurrenceType != "NONE") {
            val updated = repository.completeOccurrence(reminder)
            ReminderScheduler.cancel(context, reminder.id)
            if (!updated.completed) ReminderScheduler.schedule(context, updated)
            AlarmPlaybackService.stop(context, reminder.id)
            context.getSystemService(NotificationManager::class.java).cancel(reminder.id.toInt())
        } else {
            val completing = !reminder.completed
            repository.complete(reminder.id, completing)
            if (completing) {
                ReminderScheduler.cancel(context, reminder.id)
                AlarmPlaybackService.stop(context, reminder.id)
                context.getSystemService(NotificationManager::class.java).cancel(reminder.id.toInt())
            } else {
                val reactivated = reminder.copy(completed = false, completedAt = null, active = true, snoozedUntil = null, snoozeCount = 0)
                if (ReminderScheduler.ensureExactAlarmPermission(context)) ReminderScheduler.schedule(context, reactivated)
            }
        }
    }
    fun pause(reminder: ReminderEntity, context: Context) = viewModelScope.launch {
        if (reminder.active) {
            ReminderScheduler.cancel(context, reminder.id)
            repository.pause(reminder.id, false)
            val notifications = context.getSystemService(NotificationManager::class.java)
            notifications.cancel(reminder.id.toInt())
            notifications.cancel(reminder.id.toInt() + 600000)
            AlarmPlaybackService.stop(context, reminder.id)
        } else {
            if (!ReminderScheduler.ensureExactAlarmPermission(context)) return@launch
            repository.pause(reminder.id, true)
            ReminderScheduler.schedule(context, reminder.copy(active = true))
        }
    }
}

private data class ReminderDeleteRequest(val reminder: ReminderEntity, val occurrenceMillis: Long)
private data class ReminderOpenRequest(val reminder: ReminderEntity, val occurrenceMillis: Long)

@Composable
fun OfflineReminderTheme(content: @Composable () -> Unit) {
    val darkPreference = AppPreferencesState.darkMode.value
    val colorScheme = if (darkPreference) darkColorScheme(
        primary = Color(0xFF91C9C2),
        onPrimary = Color(0xFF163C38),
        primaryContainer = Color(0xFF315D58),
        onPrimaryContainer = Color(0xFFD4ECE8),
        secondary = Color(0xFF9DCE9F),
        secondaryContainer = Color(0xFF35523A),
        tertiary = Color(0xFF91C5D8),
        tertiaryContainer = Color(0xFF304F5A),
        surface = Color(0xFF171C1B),
        surfaceVariant = Color(0xFF2C3533),
        onSurface = Color(0xFFE7ECEA),
        onSurfaceVariant = Color(0xFFB3BDBA),
        outline = Color(0xFF87938F),
        outlineVariant = Color(0xFF434C49)
    ) else lightColorScheme(
        primary = Color(0xFF68AFA7),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD8EEEB),
        onPrimaryContainer = Color(0xFF285E59),
        secondary = Color(0xFF69A96F),
        secondaryContainer = Color(0xFFE2F1DF),
        tertiary = Color(0xFF5C9CB9),
        tertiaryContainer = Color(0xFFDCEEF5),
        surface = Color(0xFFF0F1F1),
        surfaceVariant = Color(0xFFE2E9E7),
        onSurface = Color(0xFF454B49),
        onSurfaceVariant = Color(0xFF747C79),
        outline = Color(0xFF969F9C),
        outlineVariant = Color(0xFFD5DCDA)
    )
    val defaultTypography = Typography()
    val typography = defaultTypography.copy(
        headlineLarge = defaultTypography.headlineLarge.copy(fontFamily = FontFamily.Serif),
        headlineMedium = defaultTypography.headlineMedium.copy(fontFamily = FontFamily.Serif),
        headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = FontFamily.Serif),
        titleLarge = defaultTypography.titleLarge.copy(fontFamily = FontFamily.Serif)
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}

@Composable
internal fun appElevatedSurfaceColor(): Color =
    if (AppPreferencesState.darkMode.value) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

@Composable
private fun AppLockGate(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val resetLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                val reset = withContext(Dispatchers.IO) {
                    runCatching { AppLockManager.resetAfterDeviceCredential(context) }
                }
                reset.fold(
                    onSuccess = { AppLockSession.unlock() },
                    onFailure = { failure ->
                        error = failure.message ?: "Could not reset App Lock."
                    }
                )
            }
        } else {
            error = "Device authentication was cancelled. App Lock is still enabled."
        }
    }

    fun resetWithDeviceCredential() {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isDeviceSecure) {
            error = "Set a secure screen lock in Android settings before resetting App Lock."
            return
        }
        val intent = keyguard.createConfirmDeviceCredentialIntent(
            "Confirm device identity",
            "Verify your device screen lock to reset MyTick App Lock."
        )
        if (intent == null) {
            error = "Device credential verification is unavailable on this device."
        } else {
            resetLauncher.launch(intent)
        }
    }

    if (AppLockSession.unlocked) {
        content()
    } else {
        AppLockUnlockScreen(
            onUnlock = { AppLockSession.unlock() },
            onForgotPassword = ::resetWithDeviceCredential
        )
        error?.let { message ->
            AlertDialog(
                onDismissRequest = { error = null },
                title = { Text("App Lock") },
                text = { Text(message) },
                confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppContent(vm: ReminderViewModel? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel = vm ?: viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T = modelClass.cast(ReminderViewModel(context.applicationContext as android.app.Application)) as T
    })
    val reminders by viewModel.reminders.collectAsState<List<ReminderEntity>, List<ReminderEntity>?>(initial = null)
    val reminderList = reminders.orEmpty()
    var destination by remember { mutableStateOf("Home") }
    var editReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ReminderDeleteRequest?>(null) }
    var reactivateTarget by remember { mutableStateOf<ReminderEntity?>(null) }
    var homeFilter by remember { mutableStateOf("All") }
    var homeSearchOpen by remember { mutableStateOf(false) }
    var homeSearchQuery by remember { mutableStateOf("") }
    var editorDate by remember { mutableStateOf<LocalDate?>(null) }
    var detailsTarget by remember { mutableStateOf<ReminderOpenRequest?>(null) }
    var settingsCategory by remember { mutableStateOf<String?>(null) }
    val settingsPreferences = remember {
        context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
    }
    var showRestoreIntroduction by remember {
        mutableStateOf(settingsPreferences.getString("restore_onboarding_decision", null) == null)
    }
    val destinationHistory = remember { mutableStateListOf<String>() }
    val pendingDetailsId = AppPreferencesState.openDetailsId.longValue
    val openHomeFromNotification = AppPreferencesState.openHomeFromNotification.value
    val openAddReminder = AppPreferencesState.openAddReminder.value
    val ringingIds = AppPreferencesState.ringingReminderIds.toSet()
    val ringingReminders = reminderList.filter { it.id in ringingIds && !it.completed }

    if (showRestoreIntroduction) {
        BackupInstallFlow(
            context = context,
            onStartFresh = {
                settingsPreferences.edit().putString("restore_onboarding_decision", "START_FRESH").apply()
                showRestoreIntroduction = false
            },
            onRestoreComplete = {
                settingsPreferences.edit().putString("restore_onboarding_decision", "RESTORE_SELECTED").apply()
                showRestoreIntroduction = false
                AppPreferencesState.darkMode.value = settingsPreferences.getBoolean("dark", false)
                AppPreferencesState.use24Hour.value = settingsPreferences.getBoolean("24h", false)
                AppPreferencesState.datePattern.value =
                    settingsPreferences.getString("date_pattern", "MMM d, yyyy") ?: "MMM d, yyyy"
                AppPreferencesState.startOfWeek.intValue =
                    settingsPreferences.getInt("start_of_week", DayOfWeek.SUNDAY.value)
            }
        )
        return
    }

    LaunchedEffect(reminders, pendingDetailsId, openHomeFromNotification, openAddReminder) {
        if (openAddReminder) {
            destination = "AddReminder"
            editReminder = null
            editorDate = null
            showEditor = true
            detailsTarget = null
            settingsCategory = null
            destinationHistory.clear()
            AppPreferencesState.openDetailsId.longValue = -1L
            AppPreferencesState.openHomeFromNotification.value = false
            AppPreferencesState.openAddReminder.value = false
            return@LaunchedEffect
        }
        if (openHomeFromNotification) {
            destination = "Home"
            homeFilter = "All"
            detailsTarget = null
            settingsCategory = null
            destinationHistory.clear()
            AppPreferencesState.openHomeFromNotification.value = false
        }
        val loadedReminders = reminders ?: return@LaunchedEffect
        if (pendingDetailsId >= 0) {
            detailsTarget = loadedReminders.firstOrNull { it.id == pendingDetailsId }
                ?.let { ReminderOpenRequest(it, it.scheduledAt) }
            if (detailsTarget != null) {
                destination = "Home"
                settingsCategory = null
                destinationHistory.clear()
            }
            AppPreferencesState.openDetailsId.longValue = -1L
        }
    }

    fun closeHomeSearch() {
        homeSearchOpen = false
        homeSearchQuery = ""
    }

    fun navigateTo(next: String) {
        if (next != "Home") closeHomeSearch()
        if (next != destination) {
            destinationHistory.add(destination)
            destination = next
            if (next != "Settings") settingsCategory = null
        }
    }

    fun closeEditor() {
        showEditor = false
        destination = if (destinationHistory.isNotEmpty()) destinationHistory.removeAt(destinationHistory.lastIndex) else "Home"
    }

    fun toggleDarkMode() {
        val dark = !AppPreferencesState.darkMode.value
        settingsPreferences.edit().putBoolean("dark", dark).apply()
        AppPreferencesState.darkMode.value = dark
    }

    BackHandler(enabled = destination != "Home" || showEditor || detailsTarget != null || settingsCategory != null || homeSearchOpen) {
        if (detailsTarget != null) detailsTarget = null
        else if (destination == "AddReminder") closeEditor()
        else if (destination == "Settings" && settingsCategory != null) settingsCategory = null
        else if (homeSearchOpen) closeHomeSearch()
        else if (destinationHistory.isNotEmpty()) destination = destinationHistory.removeAt(destinationHistory.lastIndex)
        else destination = "Home"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            when (destination) {
                "AddReminder" -> Unit
                "Home" -> HomeTopBar(
                    onSettings = { navigateTo("Settings") },
                    onToggleTheme = ::toggleDarkMode
                )
                else -> TopAppBar(
                    title = {
                        Text(
                            if (destination == "Settings") settingsCategory ?: "Settings" else destination,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = appElevatedSurfaceColor()
                    ),
                    navigationIcon = {
                        IconButton(onClick = {
                            if (destination == "Settings" && settingsCategory != null) settingsCategory = null
                            else if (destinationHistory.isNotEmpty()) destination = destinationHistory.removeAt(destinationHistory.lastIndex)
                            else destination = "Home"
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (destination != "Settings") {
                            IconButton(onClick = { navigateTo("Settings") }) {
                                Icon(Icons.Default.Settings, contentDescription = "Settings")
                            }
                        }
                        IconButton(onClick = ::toggleDarkMode) {
                            Icon(
                                if (AppPreferencesState.darkMode.value) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = if (AppPreferencesState.darkMode.value) "Switch to light theme" else "Switch to dark theme"
                            )
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (destination != "AddReminder") {
                Column {
                    if (destination == "Home" && homeSearchOpen) {
                        HomeSearchBar(
                            query = homeSearchQuery,
                            onQueryChange = { homeSearchQuery = it },
                            onClose = ::closeHomeSearch
                        )
                    }
                    AppBottomBar(
                        destination = destination,
                        selectedFilter = homeFilter,
                        searchActive = destination == "Home" && homeSearchOpen,
                        onHome = {
                            closeHomeSearch()
                            navigateTo("Home")
                        },
                        onCalendar = { navigateTo("Calendar") },
                        onSearch = {
                            if (destination != "Home") navigateTo("Home")
                            homeSearchOpen = true
                        },
                        onFilter = { filter ->
                            if (destination != "Home") navigateTo("Home")
                            homeFilter = filter
                        },
                        onAdd = {
                            homeFilter = "All"
                            editReminder = null
                            editorDate = null
                            showEditor = true
                            navigateTo("AddReminder")
                        }
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (ringingReminders.isNotEmpty()) {
                RingingAlarmBanner(ringingReminders) {
                    context.startActivity(Intent(context, AlarmActivity::class.java).apply {
                        putExtra("reminder_id", ringingReminders.first().id)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    })
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (destination) {
                    "Home" -> HomeScreen(
                        reminders = reminderList,
                        selectedFilter = homeFilter,
                        searchQuery = homeSearchQuery.takeIf { homeSearchOpen }.orEmpty(),
                        onEdit = { detailsTarget = ReminderOpenRequest(it, it.scheduledAt) }
                    )
                    "Calendar" -> CalendarScreen(reminderList, onEdit = { reminder, occurrence -> detailsTarget = ReminderOpenRequest(reminder, occurrence) }, onAdd = { date -> editReminder = null; editorDate = date; showEditor = true; navigateTo("AddReminder") })
                    "Settings" -> SettingsScreen(context, settingsCategory, onSelectCategory = { settingsCategory = it })
                    "AddReminder" -> AddEditReminderDialog(reminder = editReminder, initialDate = editorDate, existingReminders = reminderList, onDismiss = { closeEditor() }, onSave = { saved ->
                        if (editReminder == null) viewModel.save(saved, context) else viewModel.update(saved, context)
                        closeEditor()
                    })
                }
            }
        }
    }

    detailsTarget?.let { request ->
        val target = request.reminder
        ReminderDetailsDialog(reminder = target, occurrenceMillis = request.occurrenceMillis, onDismiss = { detailsTarget = null }, onEdit = { editReminder = target; detailsTarget = null; showEditor = true; navigateTo("AddReminder") }, onDelete = { deleteTarget = ReminderDeleteRequest(target, request.occurrenceMillis); detailsTarget = null }, onPause = { viewModel.pause(target, context); detailsTarget = null }, onComplete = {
        if (target.completed && target.scheduledAt <= System.currentTimeMillis()) {
            reactivateTarget = target
            detailsTarget = null
        } else {
            viewModel.complete(target, context)
            detailsTarget = null
        }
    }) }

    reactivateTarget?.let { target -> AddEditReminderDialog(reminder = target, existingReminders = reminderList, onDismiss = { reactivateTarget = null }, onSave = { updated ->
        viewModel.update(updated.copy(completed = false, completedAt = null, active = true, snoozedUntil = null, snoozeCount = 0), context)
        reactivateTarget = null
    }) }

    deleteTarget?.let { request ->
        ReminderDeleteDialog(
            reminder = request.reminder,
            occurrenceMillis = request.occurrenceMillis,
            onDismiss = { deleteTarget = null },
            onDeleteOccurrence = { viewModel.skipOccurrence(request.reminder, request.occurrenceMillis, context); deleteTarget = null },
            onDeleteSeries = { viewModel.delete(request.reminder, context); deleteTarget = null }
        )
    }

}

@Composable
private fun HomeTopBar(onSettings: () -> Unit, onToggleTheme: () -> Unit) {
    val accent = Color(0xFF68AFA7)
    Surface(color = appElevatedSurfaceColor()) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.app_name),
                color = accent,
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Cursive,
                fontWeight = FontWeight.Bold
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        if (AppPreferencesState.darkMode.value) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = if (AppPreferencesState.darkMode.value) "Switch to light theme" else "Switch to dark theme"
                    )
                }
            }
        }
    }
}

@Composable
private fun AppBottomBar(
    destination: String,
    onCalendar: () -> Unit,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    searchActive: Boolean,
    selectedFilter: String,
    onFilter: (String) -> Unit,
    onAdd: () -> Unit
) {
    var filterMenuExpanded by remember { mutableStateOf(false) }
    val accent = Color(0xFF68AFA7)
    Surface(color = appElevatedSurfaceColor(), shadowElevation = 4.dp) {
        Row(
            Modifier.fillMaxWidth().height(76.dp).navigationBarsPadding().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onHome) {
                Icon(
                    Icons.Default.Home,
                    contentDescription = "Home",
                    tint = if (destination == "Home") accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onCalendar) {
                Icon(
                    Icons.Default.CalendarMonth,
                    contentDescription = "Calendar",
                    tint = if (destination == "Calendar") accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onSearch) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = "Search",
                    tint = if (searchActive) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (destination != "Settings") {
                Box {
                    IconButton(onClick = { filterMenuExpanded = true }) {
                        Icon(
                            Icons.Default.FilterList,
                            contentDescription = "Reminder filters: $selectedFilter",
                            tint = if (selectedFilter == "All") MaterialTheme.colorScheme.onSurfaceVariant else accent
                        )
                    }
                    ThemedDropdownMenu(
                        expanded = filterMenuExpanded,
                        onDismissRequest = { filterMenuExpanded = false },
                        modifier = Modifier.widthIn(min = 210.dp, max = 240.dp).heightIn(max = 340.dp)
                    ) {
                        Text(
                            "Filter reminders",
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        StyledDropdownDivider()
                        reminderFilterOptions.forEach { option ->
                            StyledDropdownMenuItem(
                                label = option,
                                selected = selectedFilter == option,
                                onClick = {
                                    onFilter(option)
                                    filterMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onAdd,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(28.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("ADD")
            }
        }
    }
}

@Composable
fun HomeScreen(
    reminders: List<ReminderEntity>,
    selectedFilter: String,
    searchQuery: String,
    onEdit: (ReminderEntity) -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(reminders) {
        while (true) {
            val currentTime = System.currentTimeMillis()
            now = currentTime
            val nextReminderMillis = reminders.asSequence()
                .filterNot { it.completed }
                .map { reminder ->
                    reminder.snoozedUntil?.takeIf { it > currentTime } ?: reminder.scheduledAt
                }
                .filter { it > currentTime }
                .minOrNull()
            val untilSubMinute = nextReminderMillis?.minus(currentTime + 60_000L)
            val refreshDelay = when {
                untilSubMinute == null -> 60_000L
                untilSubMinute <= 0L -> 1_000L
                else -> minOf(60_000L, untilSubMinute)
            }
            delay(refreshDelay.coerceAtLeast(1_000L))
        }
    }
    val ringingIds = AppPreferencesState.ringingReminderIds.toSet()
    val filteredReminders = remember(reminders, selectedFilter, searchQuery, now, ringingIds) {
        val query = searchQuery.trim()
        val matchingReminders = if (query.isBlank()) reminders else reminders.filter {
            it.title.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }
        filterReminders(matchingReminders, selectedFilter, now, ringingIds)
    }
    val hasSearchQuery = searchQuery.isNotBlank()
    val sections = remember(filteredReminders, now, ringingIds) {
        classifyReminders(filteredReminders, now)
    }
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val selectedWeekStart = DayOfWeek.of(AppPreferencesState.startOfWeek.intValue)
    val weekEnd = homeWeekEndDate(today, selectedWeekStart)
    val background = if (AppPreferencesState.darkMode.value) {
        MaterialTheme.colorScheme.surface
    } else {
        Color(0xFFF0F0F0)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        if (filteredReminders.isEmpty()) {
            item(key = "home-empty") {
                EmptyState(
                    if (searchQuery.isNotBlank()) "No matching reminders"
                    else if (selectedFilter == "Completed") "No completed reminders"
                    else if (selectedFilter == "All") "No reminders yet"
                    else "No reminders in this filter"
                )
            }
        } else if (selectedFilter == "Completed") {
            item(key = "home-completed") {
                HomeReminderSection(
                    "Completed",
                    filteredReminders,
                    now,
                    onEdit,
                    background
                )
            }
        } else {
            val shownIds = mutableSetOf<Long>()
            fun takeUnique(items: List<ReminderEntity>): List<ReminderEntity> =
                sortRemindersByNextTrigger(items).filter { shownIds.add(it.id) }

            val ringing = takeUnique(sections.ringing)
            val overdue = takeUnique(sections.overdue)
            val snoozed = takeUnique(sections.snoozed)
            val missed = takeUnique(sections.missed)
            val paused = takeUnique(filteredReminders.filter { !it.active && !it.completed })
            val todayReminders = takeUnique(sections.today)
            val thisWeek = takeUnique(
                (sections.tomorrow + sections.upcoming).filter {
                    val date = Instant.ofEpochMilli(it.scheduledAt).atZone(ZoneId.systemDefault()).toLocalDate()
                    date.isAfter(today) && !date.isAfter(weekEnd)
                }
            )
            val later = takeUnique(sections.upcoming)
            val currentMonth = YearMonth.from(today)
            val thisMonth = later.filter {
                YearMonth.from(Instant.ofEpochMilli(it.scheduledAt).atZone(ZoneId.systemDefault()).toLocalDate()) == currentMonth
            }
            val afterThisMonth = later.filter {
                YearMonth.from(Instant.ofEpochMilli(it.scheduledAt).atZone(ZoneId.systemDefault()).toLocalDate()).isAfter(currentMonth)
            }
            val byMonth = thisMonth.groupBy {
                YearMonth.from(Instant.ofEpochMilli(it.scheduledAt).atZone(ZoneId.systemDefault()).toLocalDate())
            }.toSortedMap()
            val remaining = takeUnique(filteredReminders)

            if (overdue.isNotEmpty()) {
                item(key = "home-overdue") {
                    HomeReminderSection("Overdue", overdue, now, onEdit, background)
                }
            }
            if (ringing.isNotEmpty()) {
                item(key = "home-ringing") {
                    HomeReminderSection("Ringing", ringing, now, onEdit, background)
                }
            }
            if (snoozed.isNotEmpty()) {
                item(key = "home-snoozed") {
                    HomeReminderSection("Snoozed", snoozed, now, onEdit, background)
                }
            }
            if (missed.isNotEmpty()) {
                item(key = "home-missed") {
                    HomeReminderSection("Missed", missed, now, onEdit, background)
                }
            }
            if (paused.isNotEmpty()) {
                item(key = "home-paused") {
                    HomeReminderSection("Paused", paused, now, onEdit, background)
                }
            }
            if (todayReminders.isNotEmpty() || (!hasSearchQuery && (selectedFilter == "All" || selectedFilter == "Today"))) {
                item(key = "home-today") {
                    HomeReminderSection(
                        "Today",
                        todayReminders,
                        now,
                        onEdit,
                        background,
                        emptyMessage = "No upcoming reminders today"
                    )
                }
            }
            if (thisWeek.isNotEmpty() || (!hasSearchQuery && (selectedFilter == "All" || selectedFilter == "Upcoming"))) {
                item(key = "home-this-week") {
                    HomeReminderSection(
                        "This Week",
                        thisWeek,
                        now,
                        onEdit,
                        background,
                        emptyMessage = "No reminders this week"
                    )
                }
            }
            byMonth.forEach { (month, monthReminders) ->
                item(key = "home-month-$month") {
                    HomeReminderSection(
                        month.format(DateTimeFormatter.ofPattern("MMMM, yyyy", Locale.getDefault())),
                        monthReminders,
                        now,
                        onEdit,
                        background
                    )
                }
            }
            if (afterThisMonth.isNotEmpty()) {
                item(key = "home-all") {
                    HomeReminderSection("All", afterThisMonth, now, onEdit, background)
                }
            }
            if (remaining.isNotEmpty()) {
                item(key = "home-other") {
                    HomeReminderSection("Other Reminders", remaining, now, onEdit, background)
                }
            }
        }
    }
}

@Composable
private fun HomeReminderSection(
    title: String,
    reminders: List<ReminderEntity>,
    nowMillis: Long,
    onClick: (ReminderEntity) -> Unit,
    background: Color,
    emptyMessage: String? = null
) {
    val isOverdue = title == "Overdue"
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(
            title,
            Modifier.padding(bottom = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            color = if (isOverdue) Color(0xFFB96868) else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (AppPreferencesState.darkMode.value) MaterialTheme.colorScheme.surfaceVariant else Color.White
        ) {
            if (reminders.isEmpty()) {
                EmptyState(emptyMessage ?: "No reminders")
            } else {
                Column {
                    reminders.forEachIndexed { index, reminder ->
                        HomeReminderRow(reminder, nowMillis) { onClick(reminder) }
                        if (index < reminders.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 16.dp),
                                color = background
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun HomeReminderRow(reminder: ReminderEntity, nowMillis: Long, onLongClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().combinedClickable(
            onClick = {},
            onLongClick = onLongClick
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ReminderCardContent(
            reminder = reminder,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            descriptionMaxLines = 2,
            showRepeat = true,
            nowMillis = nowMillis,
            countdownLabel = homeCountdownLabel(reminder, nowMillis)
        )
    }
}

internal fun homeCountdownLabel(reminder: ReminderEntity, nowMillis: Long): String? {
    val target = reminder.snoozedUntil?.takeIf { it > nowMillis } ?: reminder.scheduledAt
    if (target <= nowMillis || reminder.completed) return null
    val remainingMillis = target - nowMillis
    if (remainingMillis < 60_000L) {
        val seconds = ((remainingMillis + 999L) / 1_000L).coerceIn(1L, 59L)
        return "$seconds sec."
    }
    val minutes = Duration.between(Instant.ofEpochMilli(nowMillis), Instant.ofEpochMilli(target)).toMinutes()
    val days = minutes / (24 * 60)
    if (days > 0) return "$days d."
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return if (hours > 0) "$hours h. $remainingMinutes m." else "$remainingMinutes m."
}

@Composable
fun EmptyState(text: String) { Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) } }

private val reminderFilterOptions = listOf(
    "All",
    "Upcoming",
    "Today",
    "Snoozed",
    "Overdue",
    "Missed",
    "Paused",
    "Completed",
    "Recurring",
    "High priority",
    "Medium priority",
    "Low priority"
)

internal fun filterReminders(
    reminders: List<ReminderEntity>,
    filter: String,
    now: Long,
    ringingIds: Set<Long>
): List<ReminderEntity> {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return sortRemindersByNextTrigger(reminders.filter { reminder ->
        if (filter == "Completed") {
            reminder.completed
        } else if (reminder.completed) {
            false
        } else {
            when (filter) {
                "Upcoming" -> reminder.active && reminder.snoozedUntil?.let { it > now } != true &&
                    Instant.ofEpochMilli(reminder.scheduledAt).atZone(zone).toLocalDate().isAfter(today.plusDays(1))
                "Today" -> reminder.active && reminder.snoozedUntil?.let { it > now } != true &&
                    reminder.scheduledAt >= now &&
                    Instant.ofEpochMilli(reminder.scheduledAt).atZone(zone).toLocalDate() == today
                "Snoozed" -> reminder.active && reminder.snoozedUntil?.let { it > now } == true
                "Missed" -> reminder.id !in ringingIds && reminder.active &&
                    reminder.dueAt?.let { it < now } != true &&
                    (reminder.snoozedUntil ?: reminder.scheduledAt) < now
                "Overdue" -> reminder.id !in ringingIds && reminder.dueAt?.let { it < now } == true
                "Paused" -> !reminder.active
                "Recurring" -> reminder.recurrenceType != "NONE"
                "High priority" -> reminder.priority == "HIGH"
                "Medium priority" -> reminder.priority == "DEFAULT"
                "Low priority" -> reminder.priority == "LOW"
                else -> true
            }
        }
    })
}

internal fun homeWeekEndDate(date: LocalDate, startOfWeek: DayOfWeek): LocalDate {
    val daysSinceWeekStart = (date.dayOfWeek.value - startOfWeek.value + 7) % 7
    return date.plusDays((6 - daysSinceWeekStart).toLong())
}

@Composable
private fun RingingAlarmBanner(reminders: List<ReminderEntity>, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        tonalElevation = 2.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.Notifications, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(
                    if (reminders.size == 1) "Alarm ringing" else "${reminders.size} reminders ringing",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    reminders.joinToString { it.title },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            Text("Open", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

internal fun formatReminderDateTime(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val timePattern = if (AppPreferencesState.use24Hour.value) "HH:mm" else "h:mm a"
    val dateTime = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val dateLabel = when (dateTime.toLocalDate()) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> dateTime.format(DateTimeFormatter.ofPattern(AppPreferencesState.datePattern.value, Locale.getDefault()))
    }
    return "$dateLabel · ${dateTime.format(DateTimeFormatter.ofPattern(timePattern, Locale.getDefault()))}"
}

@Composable
internal fun priorityColor(priority: String): Color = when (priority.uppercase()) {
    "HIGH" -> MaterialTheme.colorScheme.error
    "LOW" -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.secondary
}

private fun priorityLabel(priority: String): String = when (priority.uppercase()) {
    "HIGH" -> "High"
    "LOW" -> "Low"
    else -> "Medium"
}

private enum class ReminderVisualStatus(val label: String) {
    ACTIVE("Active"),
    RINGING("Ringing"),
    SNOOZED("Snoozed"),
    OVERDUE("Overdue"),
    MISSED("Missed"),
    PAUSED("Paused"),
    COMPLETED("Completed")
}

private data class ReminderStatusPalette(
    val container: Color,
    val foreground: Color,
    val accent: Color
)

private fun reminderVisualStatus(reminder: ReminderEntity, now: Long): ReminderVisualStatus {
    if (reminder.completed) return ReminderVisualStatus.COMPLETED
    if (reminder.id in AppPreferencesState.ringingReminderIds) return ReminderVisualStatus.RINGING
    if (reminder.dueAt?.let { it < now } == true) return ReminderVisualStatus.OVERDUE
    if (!reminder.active) return ReminderVisualStatus.PAUSED
    if (reminder.snoozedUntil?.let { it > now } == true) return ReminderVisualStatus.SNOOZED
    if (classifyReminders(listOf(reminder), now).missed.isNotEmpty()) return ReminderVisualStatus.MISSED

    return ReminderVisualStatus.ACTIVE
}

private fun reminderStateStatuses(reminder: ReminderEntity, now: Long): List<ReminderVisualStatus> = when {
    reminder.completed -> listOf(ReminderVisualStatus.COMPLETED)
    reminder.id in AppPreferencesState.ringingReminderIds -> listOf(ReminderVisualStatus.RINGING)
    else -> buildList {
        add(if (reminder.active) ReminderVisualStatus.ACTIVE else ReminderVisualStatus.PAUSED)
        if (reminder.snoozedUntil?.let { it > now } == true) add(ReminderVisualStatus.SNOOZED)
        if (reminder.dueAt?.let { it < now } == true) add(ReminderVisualStatus.OVERDUE)
        if (reminderVisualStatus(reminder, now) == ReminderVisualStatus.MISSED) add(ReminderVisualStatus.MISSED)
    }
}

private fun reminderStartsSoon(reminder: ReminderEntity, now: Long, occurrenceMillis: Long): Boolean {
    if (!reminder.active || reminder.completed) return false
    val triggerAt = reminder.snoozedUntil?.takeIf { it > now } ?: occurrenceMillis
    return triggerAt in (now + 1)..(now + 15 * 60 * 1000L)
}

@Composable
private fun upcomingReminderScale(shouldPulse: Boolean): Float {
    if (!shouldPulse) return 1f
    val transition = rememberInfiniteTransition(label = "upcoming-reminder-focus")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.012f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "upcoming-reminder-scale"
    )
    return scale
}

@Composable
private fun reminderStatusPalette(status: ReminderVisualStatus): ReminderStatusPalette {
    val dark = AppPreferencesState.darkMode.value
    return when (status) {
        ReminderVisualStatus.ACTIVE -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF234541 else 0xFFDCEFEB),
            foreground = Color(if (dark) 0xFFB4DED8 else 0xFF286A64),
            accent = Color(if (dark) 0xFF91C9C2 else 0xFF68AFA7)
        )
        ReminderVisualStatus.RINGING -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF3D3425 else 0xFFFFF3D8),
            foreground = Color(if (dark) 0xFFE5C47F else 0xFF805A10),
            accent = Color(if (dark) 0xFFD8B45E else 0xFFB27A15)
        )
        ReminderVisualStatus.SNOOZED -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF3C2D49 else 0xFFF4EDFB),
            foreground = Color(if (dark) 0xFFD6BFEA else 0xFF76539A),
            accent = Color(if (dark) 0xFFB693D7 else 0xFF76539A)
        )
        ReminderVisualStatus.OVERDUE -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF482B29 else 0xFFFBE9E7),
            foreground = Color(if (dark) 0xFFE6B0A8 else 0xFFA64D45),
            accent = Color(if (dark) 0xFFD9897E else 0xFFA64D45)
        )
        ReminderVisualStatus.MISSED -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF3A3328 else 0xFFF6F0E4),
            foreground = Color(if (dark) 0xFFD7C5A3 else 0xFF76613C),
            accent = Color(if (dark) 0xFFBDA477 else 0xFF9A7A43)
        )
        ReminderVisualStatus.PAUSED -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF343430 else 0xFFF2F1EE),
            foreground = Color(if (dark) 0xFFC5C1B8 else 0xFF77736C),
            accent = Color(if (dark) 0xFFAAA69B else 0xFF98958C)
        )
        ReminderVisualStatus.COMPLETED -> ReminderStatusPalette(
            container = Color(if (dark) 0xFF29332E else 0xFFEEF1EF),
            foreground = Color(if (dark) 0xFFB5C0B8 else 0xFF66736B),
            accent = Color(if (dark) 0xFF87968D else 0xFF839188)
        )
    }
}

@Composable
private fun ReminderStatusBadge(status: ReminderVisualStatus, palette: ReminderStatusPalette) {
    Surface(
        color = palette.container,
        contentColor = palette.foreground,
        shape = androidx.compose.foundation.shape.CircleShape
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).background(palette.accent, androidx.compose.foundation.shape.CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(
                status.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun reminderCardBackground(completed: Boolean, startsSoon: Boolean): Color = when {
    completed -> MaterialTheme.colorScheme.surfaceVariant
    startsSoon -> lerp(
        if (AppPreferencesState.darkMode.value) MaterialTheme.colorScheme.surfaceContainerLow else Color.White,
        MaterialTheme.colorScheme.primaryContainer,
        if (AppPreferencesState.darkMode.value) 0.3f else 0.48f
    )
    AppPreferencesState.darkMode.value -> MaterialTheme.colorScheme.surfaceContainerLow
    else -> Color.White
}

@Composable
private fun PriorityBadge(priority: String) {
    val color = priorityColor(priority)
    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = androidx.compose.foundation.shape.CircleShape
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Flag, contentDescription = "${priorityLabel(priority)} priority", modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(priorityLabel(priority), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun ReminderRow(
    reminder: ReminderEntity,
    onEdit: (ReminderEntity) -> Unit,
    nowMillis: Long = System.currentTimeMillis(),
    occurrenceMillis: Long = reminder.scheduledAt
) {
    val status = reminderVisualStatus(reminder, nowMillis)
    val palette = reminderStatusPalette(status)
    val startsSoon = reminderStartsSoon(reminder, nowMillis, occurrenceMillis)
    val targetBackground = reminderCardBackground(reminder.completed, startsSoon)
    val cardBackground by animateColorAsState(targetBackground, tween(600), label = "reminder-card-background")
    val focusScale = upcomingReminderScale(startsSoon)
    ElevatedCard(
        onClick = { onEdit(reminder) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).scale(focusScale),
        colors = CardDefaults.elevatedCardColors(
            containerColor = cardBackground
        )
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).alpha(if (reminder.completed) 0.62f else 1f)) {
            Box(
                Modifier.width(4.dp).fillMaxHeight()
                    .background(palette.accent, RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
            )
            Column(Modifier.weight(1f).padding(14.dp)) {
                ReminderCardContent(
                    reminder = reminder,
                    descriptionMaxLines = 2,
                    showRepeat = true,
                    occurrenceMillis = occurrenceMillis,
                    nowMillis = nowMillis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCardContent(
    reminder: ReminderEntity,
    modifier: Modifier = Modifier,
    descriptionMaxLines: Int = Int.MAX_VALUE,
    showRepeat: Boolean = false,
    occurrenceMillis: Long = reminder.scheduledAt,
    nowMillis: Long = System.currentTimeMillis(),
    countdownLabel: String? = null
) {
    val statuses = reminderStateStatuses(reminder, nowMillis)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                reminder.title,
                Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold
            )
            countdownLabel?.let {
                Text(
                    it,
                    color = Color(0xFF68AFA7),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            PriorityBadge(reminder.priority)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                formatReminderDateTime(occurrenceMillis),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                statuses.forEach { status ->
                    ReminderStatusBadge(status, reminderStatusPalette(status))
                }
            }
        }
        if (reminder.description.isNotBlank()) {
            Text(reminder.description, maxLines = descriptionMaxLines)
        }
        reminder.snoozedUntil?.let {
            Text(
                formatReminderDateTime(it),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        reminder.dueAt?.let {
            Text("Due: " + formatReminderDateTime(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
        if (showRepeat && reminder.recurrenceType != "NONE") {
            Text("Repeats: ${reminder.recurrenceType.lowercase()}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal fun reminderRepeatDetails(reminder: ReminderEntity): String? {
    val interval = reminder.interval.coerceAtLeast(1)
    val zone = runCatching { ZoneId.of(reminder.timezone) }.getOrDefault(ZoneId.systemDefault())
    val scheduledDate = Instant.ofEpochMilli(reminder.scheduledAt).atZone(zone).toLocalDate()
    val selectedDays = reminder.weekdays.split(",").mapNotNull { value ->
        runCatching { DayOfWeek.valueOf(value.trim().uppercase()) }.getOrNull()
    }.toSet()
    val days = DayOfWeek.values().filter { it in selectedDays }
        .joinToString(", ") { it.name.lowercase().replaceFirstChar { first -> first.uppercase() } }
    val dayOfMonth = if (reminder.monthlyDaySet) reminder.monthlyDay else scheduledDate.dayOfMonth
    val month = if (reminder.yearlyDateSet) reminder.yearlyMonth else scheduledDate.monthValue
    val yearDay = if (reminder.yearlyDateSet) reminder.yearlyDay else scheduledDate.dayOfMonth
    val monthName = Month.of(month.coerceIn(1, 12)).name.lowercase()
        .replaceFirstChar { first -> first.uppercase() }
    fun intervalLabel(unit: String) = if (interval == 1) "Every $unit" else "Every $interval ${unit}s"

    return when (reminder.recurrenceType) {
        "NONE" -> null
        "DAILY" -> intervalLabel("day")
        "WEEKLY" -> intervalLabel("week") + if (days.isNotBlank()) " on $days" else ""
        "MONTHLY" -> intervalLabel("month") + " on the ${dayOfMonth.ordinalDay()}"
        "YEARLY" -> intervalLabel("year") + " on $monthName ${yearDay.ordinalDay()}"
        "CUSTOM_DAYS" -> intervalLabel("day")
        "CUSTOM_WEEKS" -> intervalLabel("week") + if (days.isNotBlank()) " on $days" else ""
        "CUSTOM_MONTHS" -> intervalLabel("month") + " on the ${dayOfMonth.ordinalDay()}"
        "CUSTOM_YEARS" -> intervalLabel("year") + " on $monthName ${yearDay.ordinalDay()}"
        else -> reminder.recurrenceType.lowercase().replace('_', ' ')
    }
}

private fun Int.ordinalDay(): String {
    val suffix = when {
        this % 100 in 11..13 -> "th"
        this % 10 == 1 -> "st"
        this % 10 == 2 -> "nd"
        this % 10 == 3 -> "rd"
        else -> "th"
    }
    return "$this$suffix"
}

@Composable
fun ReminderDetailsDialog(reminder: ReminderEntity, occurrenceMillis: Long, onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onPause: () -> Unit, onComplete: () -> Unit) {
    val typeLabel = when (reminder.alarmType) {
        "LOUD_ALARM" -> "Alarm"
        "SILENT_REMINDER" -> "Silent reminder"
        else -> "Notification"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.98f).widthIn(max = 600.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        reminder.title,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    PriorityBadge(reminder.priority)
                }
                if (reminder.description.isNotBlank()) {
                    Text(
                        reminder.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReminderDetailRow(Icons.Default.CalendarMonth, "Reminder", formatReminderDateTime(occurrenceMillis))
                reminder.dueAt?.let {
                    val occurrenceDueAt = if (reminder.recurrenceType == "NONE") it
                    else it + (occurrenceMillis - reminder.scheduledAt)
                    ReminderDetailRow(Icons.Default.Alarm, "Due", formatReminderDateTime(occurrenceDueAt), isError = true)
                }
                ReminderDetailRow(Icons.Default.Notifications, "Type", typeLabel)
                reminderRepeatDetails(reminder)?.let { ReminderDetailRow(Icons.Default.Repeat, "Repeats", it) }
                reminder.snoozedUntil?.let { ReminderDetailRow(Icons.Default.Snooze, "Next alarm", formatReminderDateTime(it)) }
                if (reminder.recurrenceType != "NONE") {
                    reminder.repeatUntil?.let {
                        ReminderDetailRow(
                            Icons.Default.Event,
                            "Repeat ends",
                            Instant.ofEpochMilli(it).atZone(ZoneId.of(reminder.timezone))
                                .format(DateTimeFormatter.ofPattern(AppPreferencesState.datePattern.value))
                        )
                    }
                    reminder.maxOccurrences?.let { ReminderDetailRow(Icons.Default.Repeat, "Maximum repeats", it.toString()) }
                }
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!reminder.completed) {
                    Button(
                        onClick = onPause,
                        Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(if (reminder.active) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (reminder.active) "Pause reminder" else "Resume reminder",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReminderActionButton(
                        Icons.Default.Edit,
                        "Edit",
                        Modifier.weight(1f),
                        onEdit
                    )
                    ReminderActionButton(
                        if (reminder.completed) Icons.Default.Refresh else Icons.Default.Check,
                        when {
                            reminder.completed -> "Restore"
                            reminder.recurrenceType != "NONE" -> "Done"
                            else -> "Complete"
                        },
                        Modifier.weight(1f),
                        onComplete
                    )
                    ReminderActionButton(
                        Icons.Default.Delete,
                        "Delete",
                        Modifier.weight(1f),
                        onDelete,
                        isDestructive = true
                    )
                }
            }
        },
        shape = RoundedCornerShape(24.dp),
        containerColor = appElevatedSurfaceColor()
    )
}

@Composable
private fun ReminderDetailRow(icon: ImageVector, label: String, value: String, isError: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            Modifier.size(38.dp),
            shape = RoundedCornerShape(13.dp),
            color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ReminderActionButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit,
    isDestructive: Boolean = false
) {
    val container = if (isDestructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val content = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 3.dp, vertical = 6.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReminderDeleteDialog(
    reminder: ReminderEntity,
    occurrenceMillis: Long,
    onDismiss: () -> Unit,
    onDeleteOccurrence: () -> Unit,
    onDeleteSeries: () -> Unit
) {
    val recurring = reminder.recurrenceType != "NONE"
    val canDeleteOccurrence = recurring && !reminder.completed &&
        occurrenceMillis >= reminder.scheduledAt
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (recurring) "Delete recurring reminder?" else "Delete reminder?") },
        text = {
            Text(
                if (recurring) "Choose whether to delete this occurrence or the entire series."
                else "This permanently removes ${reminder.title}."
            )
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (canDeleteOccurrence) {
                    TextButton(onClick = onDeleteOccurrence) { Text("Only this occurrence") }
                }
                TextButton(onClick = onDeleteSeries) {
                    Text(if (recurring) "Entire series" else "Delete")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun HomeSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit
) {
    Surface(color = appElevatedSurfaceColor(), shadowElevation = 4.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Search title or description") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appElevatedSurfaceColor(),
                    unfocusedContainerColor = appElevatedSurfaceColor()
                )
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close search")
            }
        }
    }
}

@Composable
private fun MonthYearPickerButton(
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        Surface(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose month and year", tint = MaterialTheme.colorScheme.primary)
            }
        }
        ThemedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = maxWidth).heightIn(max = 340.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonthChange(month.minusYears(1)) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous year")
                }
                Text(
                    month.year.toString(),
                    Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = { onMonthChange(month.plusYears(1)) }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next year")
                }
            }
            StyledDropdownDivider()
            Month.values().forEachIndexed { index, option ->
                StyledDropdownMenuItem(
                    label = option.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()),
                    selected = month.monthValue == option.value,
                    onClick = {
                        onMonthChange(YearMonth.of(month.year, option))
                        expanded = false
                    },
                    icon = Icons.Default.CalendarMonth
                )
                if (index < Month.values().lastIndex) StyledDropdownDivider()
            }
        }
    }
}

@Composable
private fun MintDatePickerDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    val today = LocalDate.now()
    val selectableInitialDate = initialDate.coerceAtLeast(today)
    var visibleMonth by remember(initialDate, today) { mutableStateOf(YearMonth.from(selectableInitialDate)) }
    var selectedDate by remember(initialDate, today) { mutableStateOf(selectableInitialDate) }
    val weekStart = AppPreferencesState.startOfWeek.intValue
    val firstDay = visibleMonth.atDay(1)
    val startOffset = (firstDay.dayOfWeek.value - weekStart + 7) % 7
    val daysInMonth = visibleMonth.lengthOfMonth()
    val weekRows = (startOffset + daysInMonth + 6) / 7

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).padding(12.dp),
            shape = RoundedCornerShape(24.dp),
            color = appElevatedSurfaceColor(),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            shadowElevation = 10.dp
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 760.dp).verticalScroll(rememberScrollState())
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Select Date", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { visibleMonth = visibleMonth.minusMonths(1) },
                            modifier = Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                        ) { Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month") }
                        MonthYearPickerButton(
                            month = visibleMonth,
                            onMonthChange = { visibleMonth = it },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = { visibleMonth = visibleMonth.plusMonths(1) },
                            modifier = Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                        ) { Icon(Icons.Default.ChevronRight, contentDescription = "Next month") }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp)) {
                            repeat(7) { index ->
                                val day = DayOfWeek.of((weekStart - 1 + index) % 7 + 1)
                                Text(
                                    day.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()),
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    for (row in 0 until weekRows) {
                        Row(Modifier.fillMaxWidth()) {
                            for (column in 0 until 7) {
                                val dayNumber = row * 7 + column - startOffset + 1
                                if (dayNumber in 1..daysInMonth) {
                                    val date = visibleMonth.atDay(dayNumber)
                                    val isSelected = selectedDate == date
                                    val isToday = date == today
                                    val isPast = date.isBefore(today)
                                    Surface(
                                        onClick = { selectedDate = date },
                                        enabled = !isPast,
                                        modifier = Modifier.weight(1f).aspectRatio(1f).padding(2.dp),
                                        shape = androidx.compose.foundation.shape.CircleShape,
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            isPast -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                            else -> Color.Transparent
                                        },
                                        contentColor = when {
                                            isSelected -> MaterialTheme.colorScheme.onPrimary
                                            isPast -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        border = if (isToday && !isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                dayNumber.toString(),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f).aspectRatio(1f).padding(2.dp))
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    ) { Text("Cancel") }
                    Button(
                        onClick = { onSelectDate(selectedDate) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        enabled = !selectedDate.isBefore(today)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Select")
                    }
                }
            }
        }
    }
}

@Composable
fun CalendarScreen(reminders: List<ReminderEntity>, onEdit: (ReminderEntity, Long) -> Unit, onAdd: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val zone = ZoneId.systemDefault()
    fun changeMonth(newMonth: YearMonth) {
        month = newMonth
        selectedDate = newMonth.atDay(selectedDate.dayOfMonth.coerceAtMost(newMonth.lengthOfMonth()))
    }
    val monthStart = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthEnd = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthOccurrences = remember(reminders, month) {
        reminders.flatMap { reminder ->
            calendarOccurrencesInRange(reminder, monthStart, monthEnd).map { occurrence -> reminder to occurrence }
        }
    }
    val occurrenceCounts = remember(monthOccurrences) {
        monthOccurrences.groupingBy { Instant.ofEpochMilli(it.second).atZone(zone).toLocalDate() }.eachCount()
    }
    val selectedOccurrences = remember(monthOccurrences, selectedDate) {
        monthOccurrences.filter { Instant.ofEpochMilli(it.second).atZone(zone).toLocalDate() == selectedDate }
            .sortedWith(
                compareBy<Pair<ReminderEntity, Long>> { it.first.completed }
                    .thenBy { it.first.snoozedUntil ?: it.second }
                    .thenBy { it.first.id }
            )
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { changeMonth(month.minusMonths(1)) },
                modifier = Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            ) { Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month") }
            MonthYearPickerButton(
                month = month,
                onMonthChange = ::changeMonth,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
            )
            IconButton(
                onClick = { changeMonth(month.plusMonths(1)) },
                modifier = Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            ) { Icon(Icons.Default.ChevronRight, contentDescription = "Next month") }
        }
        val first = month.atDay(1)
        val weekStart = AppPreferencesState.startOfWeek.intValue
        val startOffset = (first.dayOfWeek.value - weekStart + 7) % 7
        val days = month.lengthOfMonth()
        val weekRows = (startOffset + days + 6) / 7
        Spacer(Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        ) {
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp, horizontal = 2.dp)) {
                repeat(7) { index ->
                    val day = DayOfWeek.of((weekStart - 1 + index) % 7 + 1)
                    Text(
                        day.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        for (row in 0 until weekRows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val index = row * 7 + col - startOffset + 1
                    if (index in 1..days) {
                        val date = month.atDay(index)
                        val count = occurrenceCounts[date] ?: 0
                        val isSelected = selectedDate == date
                        TextButton(
                            onClick = { selectedDate = date },
                            modifier = Modifier.weight(1f).aspectRatio(1f).padding(2.dp).semantics {
                                val reminderLabel = if (count == 1) "reminder" else "reminders"
                                contentDescription = "${date.format(DateTimeFormatter.ofPattern(AppPreferencesState.datePattern.value))}, $count $reminderLabel"
                            },
                            shape = androidx.compose.foundation.shape.CircleShape,
                            border = if (date == LocalDate.now(zone) && !isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                            contentPadding = PaddingValues(2.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text(index.toString(), fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                                if (count > 0) {
                                    Text(
                                        count.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f).aspectRatio(1f).padding(2.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp)); Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(selectedDate.format(DateTimeFormatter.ofPattern(AppPreferencesState.datePattern.value)), style = MaterialTheme.typography.titleMedium); Spacer(Modifier.weight(1f)); TextButton(onClick = { onAdd(selectedDate) }) { Text("Add") } }
        if (selectedOccurrences.isEmpty()) EmptyState("No reminders for this date") else LazyColumn {
            items(selectedOccurrences, key = { "${it.first.id}:${it.second}" }) { entry ->
                val reminder = entry.first
                val occurrence = entry.second
                ReminderRow(
                    reminder = reminder,
                    onEdit = { onEdit(reminder, occurrence) },
                    nowMillis = now,
                    occurrenceMillis = occurrence
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(context: Context, selectedCategory: String?, onSelectCategory: (String?) -> Unit) {
    val prefs = remember { context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var twentyFour by remember { mutableStateOf(prefs.getBoolean("24h", false)) }
    var vibration by remember { mutableStateOf(prefs.getBoolean("vibration", true)) }
    var defaultSound by remember { mutableStateOf(prefs.getBoolean("default_sound", true)) }
    var datePattern by remember { mutableStateOf(prefs.getString("date_pattern", "MMM d, yyyy") ?: "MMM d, yyyy") }
    var weekStart by remember { mutableIntStateOf(prefs.getInt("start_of_week", DayOfWeek.SUNDAY.value)) }
    var defaultAlarmType by remember { mutableStateOf(prefs.getString("default_alarm_type", "LOUD_ALARM") ?: "LOUD_ALARM") }
    var alarmVolume by remember { mutableIntStateOf(prefs.getInt("alarm_volume", 100).coerceIn(0, 100)) }
    var notificationsEnabled by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    var notificationSound by remember { mutableStateOf(prefs.getBoolean("notification_sound", true)) }
    var notificationVibration by remember { mutableStateOf(prefs.getBoolean("notification_vibration", true)) }
    var openAlarmFromNotification by remember { mutableStateOf(prefs.getString("notification_behavior", "ALARM_SCREEN") != "APP") }
    var snoozeUnit by remember { mutableStateOf(prefs.getString("snooze_unit", "MINUTES") ?: "MINUTES") }
    var snoozeValue by remember { mutableStateOf(prefs.getInt("snooze", 10).let { minutes -> when (prefs.getString("snooze_unit", "MINUTES")) { "HOURS" -> minutes / 60; "DAYS" -> minutes / 1440; else -> minutes } }.toString()) }
    var snoozeLimit by remember { mutableIntStateOf(prefs.getInt("snooze_limit", 5).let { if (it < 1) 5 else it }) }
    var cleanupValue by remember { mutableStateOf(prefs.getInt("cleanup_value", 30).toString()) }
    var cleanupUnit by remember { mutableStateOf(prefs.getString("cleanup_unit", "DAYS") ?: "DAYS") }
    var defaultRingtoneUri by remember { mutableStateOf(prefs.getString("default_ringtone_uri", null)) }
    var snoozeUnitMenu by remember { mutableStateOf(false) }
    var testRingtone by remember { mutableStateOf<android.media.Ringtone?>(null) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showTerms by remember { mutableStateOf(false) }
    var showSupport by remember { mutableStateOf(false) }
    var alarmRingMinutes by remember { mutableIntStateOf(prefs.getInt("alarm_ring_minutes", 5).coerceIn(1, 30)) }
    var appLockEnabled by remember { mutableStateOf(AppLockManager.isEnabled(context)) }
    var appLockTimeout by remember { mutableIntStateOf(AppLockManager.timeoutMinutes(context)) }
    var appLockDialog by remember { mutableStateOf<AppLockDialogMode?>(null) }
    var showAppLockSettingsPage by remember { mutableStateOf(false) }
    var showAppLockSettingsAuth by remember { mutableStateOf(false) }
    var disableConfirmationPassword by remember { mutableStateOf<CharArray?>(null) }
    var securityMessage by remember { mutableStateOf<String?>(null) }
    var shortcutMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) { onDispose { testRingtone?.stop() } }

    val appLockResetLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                val resetResult = withContext(Dispatchers.IO) {
                    runCatching { AppLockManager.resetAfterDeviceCredential(context) }
                }
                resetResult.fold(
                    onSuccess = {
                        appLockEnabled = false
                        showAppLockSettingsPage = false
                        showAppLockSettingsAuth = false
                        AppLockSession.unlock()
                        securityMessage = "App Lock was reset. Turn it on again to set a new App Password. Your reminders and backups were not deleted."
                    },
                    onFailure = { failure ->
                        securityMessage = failure.message ?: "Could not reset App Lock."
                    }
                )
            }
        } else {
            securityMessage = "Device authentication was cancelled. App Lock is still enabled."
        }
    }

    fun resetAppLockWithDeviceCredential() {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isDeviceSecure) {
            securityMessage = "Set a secure screen lock in Android settings before resetting App Lock."
            return
        }
        val intent = keyguard.createConfirmDeviceCredentialIntent(
            "Confirm device identity",
            "Verify your device screen lock to reset MyTick App Lock."
        )
        if (intent == null) {
            securityMessage = "Device credential verification is unavailable on this device."
        } else {
            appLockResetLauncher.launch(intent)
        }
    }

    fun openAppLockSettings() {
        if (!appLockEnabled) return
        if (AppLockManager.hasPassword(context)) showAppLockSettingsAuth = true
        else showAppLockSettingsPage = true
    }

    fun closeAppLockSettings() {
        showAppLockSettingsPage = false
        if (!AppLockManager.hasPassword(context)) appLockEnabled = false
    }

    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            defaultRingtoneUri = result.data?.pickedRingtoneUri()?.toString()
            prefs.edit().putString("default_ringtone_uri", defaultRingtoneUri).apply()
        }
    }
    val ringtoneName = remember(defaultRingtoneUri) {
        defaultRingtoneUri?.let { uri -> try { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) } catch (_: Exception) { null } } ?: "System default alarm"
    }

    fun saveDefaultSnooze(valueText: String = snoozeValue, unit: String = snoozeUnit) {
        val value = valueText.toIntOrNull()?.coerceIn(1, 365) ?: 10
        val minutes = when (unit) { "HOURS" -> value * 60; "DAYS" -> value * 1440; else -> value }
        prefs.edit().putInt("snooze", minutes).putString("snooze_unit", unit).apply()
    }

    fun submitAppLock(mode: AppLockDialogMode, current: CharArray?, password: CharArray?, confirmation: CharArray?) {
        if (mode != AppLockDialogMode.DISABLE && password?.contentEquals(confirmation ?: charArrayOf()) != true) {
            current?.fill('\u0000')
            password?.fill('\u0000')
            confirmation?.fill('\u0000')
            appLockDialog = null
            securityMessage = "The new password and confirmation do not match."
            return
        }
        val passwordForDisableConfirmation = if (mode == AppLockDialogMode.DISABLE) current?.copyOf() else null
        appLockDialog = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val valid = when (mode) {
                        AppLockDialogMode.ENABLE -> {
                            AppLockManager.enable(context, password ?: charArrayOf())
                            true
                        }
                        AppLockDialogMode.CHANGE -> {
                            AppLockManager.changePassword(context, current ?: charArrayOf(), password ?: charArrayOf())
                            true
                        }
                        AppLockDialogMode.DISABLE ->
                            AppLockManager.verify(context, current ?: charArrayOf())
                    }
                    Result.success(valid)
                } catch (failure: Exception) {
                    Result.failure(failure)
                } finally {
                    current?.fill('\u0000')
                    password?.fill('\u0000')
                    confirmation?.fill('\u0000')
                }
            }
            result.fold(
                onSuccess = { valid ->
                    if (!valid) {
                        passwordForDisableConfirmation?.fill('\u0000')
                        securityMessage = "The current password is incorrect."
                    } else when (mode) {
                        AppLockDialogMode.ENABLE -> {
                            appLockEnabled = true
                            AppLockSession.unlock()
                            securityMessage = "App Lock is enabled."
                        }
                        AppLockDialogMode.CHANGE ->
                            securityMessage = "App Lock password changed successfully."
                        AppLockDialogMode.DISABLE ->
                            disableConfirmationPassword = passwordForDisableConfirmation
                    }
                },
                onFailure = { failure ->
                    passwordForDisableConfirmation?.fill('\u0000')
                    securityMessage = failure.message ?: "Could not update App Lock."
                }
            )
        }
    }

    if (showAppLockSettingsPage) {
        BackHandler(onBack = ::closeAppLockSettings)
        AppLockSettingsPage(
            timeoutMinutes = appLockTimeout,
            onTimeoutChange = { minutes ->
                try {
                    AppLockManager.setTimeoutMinutes(context, minutes)
                    appLockTimeout = minutes
                } catch (failure: Exception) {
                    securityMessage = failure.message ?: "Could not save the lock timeout."
                }
            },
            onBack = { showAppLockSettingsPage = false },
            onForgotPassword = ::resetAppLockWithDeviceCredential,
            onSetupCancelled = ::closeAppLockSettings,
            onMessage = { securityMessage = it }
        )
    } else {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (selectedCategory == null) {
            val categories = listOf(
                "General settings" to Icons.Default.Tune,
                "Snooze settings" to Icons.Default.Alarm,
                "Alarm & sound" to Icons.Default.VolumeUp,
                "Notification settings" to Icons.Default.Notifications,
                "Data & storage" to Icons.Default.CloudOff,
                "Security & Privacy" to Icons.Default.Lock,
                "About" to Icons.Default.Info
            )
            items(categories.size) { index ->
                val (title, icon) = categories[index]
                ElevatedCard(
                    onClick = { onSelectCategory(title) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = appElevatedSurfaceColor()
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Icon(Icons.Default.ChevronRight, null)
                    }
                }
            }
            return@LazyColumn
        }

        if (selectedCategory == "General settings") item { SettingsCard(null) {
            SettingsToggle("Dark theme", dark) { dark = it; prefs.edit().putBoolean("dark", it).apply(); AppPreferencesState.darkMode.value = it }
            SettingsToggle("24-hour time", twentyFour) { twentyFour = it; prefs.edit().putBoolean("24h", it).apply(); AppPreferencesState.use24Hour.value = it }
            Text(
                "Date format",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("MMM d, yyyy", "dd/MM/yyyy", "yyyy-MM-dd").forEach { pattern ->
                    FilterChip(selected = datePattern == pattern, onClick = { datePattern = pattern; AppPreferencesState.datePattern.value = pattern; prefs.edit().putString("date_pattern", pattern).apply() }, label = { Text(when (pattern) { "dd/MM/yyyy" -> "D/M/Y"; "yyyy-MM-dd" -> "Y-M-D"; else -> "M D, Y" }) }, modifier = Modifier.weight(1f))
                }
            }
            Text(
                "Start of week",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY).forEach { day ->
                    FilterChip(selected = weekStart == day.value, onClick = { weekStart = day.value; AppPreferencesState.startOfWeek.intValue = day.value; prefs.edit().putInt("start_of_week", day.value).apply() }, label = { Text(day.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
            Text(
                "Default reminder type",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("NOTIFICATION" to "Notification", "LOUD_ALARM" to "Alarm").forEach { (type, label) ->
                    FilterChip(selected = defaultAlarmType == type, onClick = { defaultAlarmType = type; prefs.edit().putString("default_alarm_type", type).apply() }, label = { Text(label) }, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(8.dp))
            SettingsLabelWithInfo(
                "Home screen shortcut",
                "Add a + Reminder icon to your home screen for quick access."
            )
            Button(
                onClick = { shortcutMessage = requestAddReminderShortcut(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add + Reminder to Home screen")
            }
            shortcutMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } }
        if (selectedCategory == "Snooze settings") item { SettingsCard(null) {
            SettingsLabelWithInfo(
                "Snooze duration",
                "Use this when a reminder is snoozed without a custom duration."
            )
            Spacer(Modifier.height(10.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(snoozeValue, { val value = it.filter(Char::isDigit).take(3); snoozeValue = value; saveDefaultSnooze(value, snoozeUnit) }, Modifier.weight(1f), label = { Text("Value") }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { snoozeUnitMenu = true }) { Text(snoozeUnit.lowercase().replaceFirstChar { it.uppercase() }); Icon(Icons.Default.ArrowDropDown, null) }
                    ThemedDropdownMenu(
                        expanded = snoozeUnitMenu,
                        onDismissRequest = { snoozeUnitMenu = false },
                        modifier = Modifier.widthIn(min = 112.dp).heightIn(max = 240.dp)
                    ) {
                        val units = listOf("MINUTES", "HOURS", "DAYS")
                        units.forEachIndexed { index, unit ->
                            val icon = when (unit) {
                                "MINUTES" -> Icons.Default.AccessTime
                                "HOURS" -> Icons.Default.Schedule
                                else -> Icons.Default.CalendarToday
                            }
                            StyledDropdownMenuItem(
                                label = unit.lowercase().replaceFirstChar { it.uppercase() },
                                selected = snoozeUnit == unit,
                                onClick = {
                                    snoozeUnit = unit
                                    snoozeUnitMenu = false
                                    saveDefaultSnooze(snoozeValue, unit)
                                },
                                icon = icon
                            )
                            if (index < units.lastIndex) StyledDropdownDivider()
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Maximum snoozes per reminder occurrence",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(1 to "1", 2 to "2", 3 to "3", 5 to "5", 10 to "10").forEach { (limit, label) -> FilterChip(selected = snoozeLimit == limit, onClick = { snoozeLimit = limit; prefs.edit().putInt("snooze_limit", limit).apply() }, label = { Text(label) }) } }
        } }
        if (selectedCategory == "Alarm & sound") item { SettingsCard(null) {
            Text(
                "Ringing duration",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 2, 5, 10, 30).forEach { minutes -> FilterChip(selected = alarmRingMinutes == minutes, onClick = { alarmRingMinutes = minutes; prefs.edit().putInt("alarm_ring_minutes", minutes).apply() }, label = { Text("${minutes}m") }, modifier = Modifier.weight(1f)) }
            }
            SettingsToggle(
                "Default sound",
                defaultSound,
                infoDescription = "Used by all reminders unless a specific reminder overrides it."
            ) { defaultSound = it; prefs.edit().putBoolean("default_sound", it).apply() }
            SettingsToggle(
                "Default vibration",
                vibration,
                infoDescription = "Used by all reminders unless a specific reminder overrides it."
            ) { vibration = it; prefs.edit().putBoolean("vibration", it).apply() }
            Spacer(Modifier.height(10.dp)); OutlinedButton(onClick = {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply { putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM); putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true); putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true); defaultRingtoneUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) } }
                ringtonePicker.launch(intent)
            }, Modifier.fillMaxWidth()) { Text("$ringtoneName") }
            if (defaultRingtoneUri != null) TextButton(onClick = { defaultRingtoneUri = null; prefs.edit().remove("default_ringtone_uri").apply() }) { Text("Use system default") }
            SettingsLabelWithInfo(
                "Alarm volume: $alarmVolume%",
                "Per-ringtone volume requires Android 9 or later; older devices use their system alarm volume."
            )
            Slider(value = alarmVolume.toFloat(), onValueChange = { alarmVolume = it.roundToInt().coerceIn(0, 100) }, onValueChangeFinished = { prefs.edit().putInt("alarm_volume", alarmVolume).apply() }, valueRange = 0f..100f, enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            OutlinedButton(onClick = {
                testRingtone?.stop()
                val uri = defaultRingtoneUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val test = RingtoneManager.getRingtone(context, uri)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) test?.volume = alarmVolume / 100f
                testRingtone = test
                test?.play()
                scope.launch { kotlinx.coroutines.delay(4000); if (testRingtone === test) { test?.stop(); testRingtone = null } }
            }, enabled = alarmVolume > 0) { Icon(Icons.Default.PlayArrow, "Test ringtone"); Text("Test ringtone") }
            Spacer(Modifier.height(12.dp))
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            val exact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
            SettingsLabelWithInfo(
                "Alarm access",
                if (exact) "Exact alarms are available."
                else "Exact alarm access is disabled. Open system settings to enable it."
            )
            if (!exact) TextButton(onClick = { context.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }) }) { Text("Open exact alarm settings") }
            if (Build.VERSION.SDK_INT >= 34) {
                val manager = context.getSystemService(NotificationManager::class.java)
                val fullScreenAllowed = manager.canUseFullScreenIntent()
                Spacer(Modifier.height(8.dp))
                SettingsLabelWithInfo(
                    "Full-screen alarm access",
                    if (fullScreenAllowed) "Full-screen alarm access is available. Loud alarms can open the alarm controls over the lock screen."
                    else "Android will show a notification instead of opening the alarm controls. Tap the notification to snooze or stop."
                )
                if (!fullScreenAllowed) TextButton(onClick = { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).setData(Uri.parse("package:${context.packageName}")).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }) }) { Text("Open full-screen alarm settings") }
            }
        } }
        if (selectedCategory == "Notification settings") item { SettingsCard(null) {
            SettingsToggle(
                "Notifications",
                notificationsEnabled,
                infoDescription = "Notification delivery also follows Android notification permission and channel settings."
            ) { notificationsEnabled = it; prefs.edit().putBoolean("notifications_enabled", it).apply() }
            SettingsToggle("Sound", notificationSound) { notificationSound = it; prefs.edit().putBoolean("notification_sound", it).apply() }
            SettingsToggle("Vibration", notificationVibration) { notificationVibration = it; prefs.edit().putBoolean("notification_vibration", it).apply() }
            Text(
                "When notification is tapped",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = openAlarmFromNotification, onClick = { openAlarmFromNotification = true; prefs.edit().putString("notification_behavior", "ALARM_SCREEN").apply() }, label = { Text("Alarm screen") })
                FilterChip(selected = !openAlarmFromNotification, onClick = { openAlarmFromNotification = false; prefs.edit().putString("notification_behavior", "APP").apply() }, label = { Text("Home screen") })
            }
        } }
        if (selectedCategory == "Data & storage") item {
            BackupRestoreSettings(context) { securityMessage = it }
        }
        if (selectedCategory == "Data & storage") item { SettingsCard(null) {
            SettingsLabelWithInfo(
                "Auto-delete completed reminders",
                "Completed reminders older than this period will be removed from device storage."
            )
            Spacer(Modifier.height(10.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(cleanupValue, { value -> cleanupValue = value.filter(Char::isDigit).take(3); prefs.edit().putInt("cleanup_value", cleanupValue.toIntOrNull()?.coerceIn(1, 365) ?: 30).apply(); CleanupWorker.schedule(context); CleanupWorker.runNow(context) }, Modifier.weight(1f), label = { Text("") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("DAYS", "MONTHS", "YEARS").forEach { unit -> FilterChip(selected = cleanupUnit == unit, onClick = { cleanupUnit = unit; prefs.edit().putString("cleanup_unit", unit).apply(); CleanupWorker.schedule(context); CleanupWorker.runNow(context) }, label = { Text(unit.lowercase().replaceFirstChar { it.uppercase() }) }) } }
            }
        } }
        if (selectedCategory == "About") item { SettingsCard(null) {
            Text("MyTick", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Version ${context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Unknown"}", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { showPrivacy = true }) { Text("Privacy Policy") }
            TextButton(onClick = { showTerms = true }) { Text("Terms & Conditions") }
            TextButton(onClick = { showSupport = true }) { Text("Contact / Support") }
        } }
        if (selectedCategory == "Security & Privacy") {
            item {
                SettingsCard("App Lock") {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "App Lock",
                            modifier = Modifier.weight(1f).clickable(enabled = appLockEnabled) {
                                openAppLockSettings()
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        SettingsInfoButton(
                            "Set an App Password, then optionally add a PIN, Pattern, or Android-managed biometric unlock. Tap the App Lock label to manage methods.",
                            title = "App Lock"
                        )
                        Switch(
                            checked = appLockEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    appLockEnabled = true
                                    if (AppLockManager.hasPassword(context)) {
                                        showAppLockSettingsAuth = true
                                    } else {
                                        showAppLockSettingsPage = true
                                    }
                                } else {
                                    appLockDialog = AppLockDialogMode.DISABLE
                                }
                            },
                            modifier = Modifier.semantics { contentDescription = "App Lock" }
                        )
                    }
                }
            }
            item {
                SettingsCard(
                    "Privacy information",
                    infoDescription = "Reminders and settings remain stored locally unless you explicitly use a cloud backup. Automatic Backup remains off by default. A future cloud backup must be encrypted on this device and recoverable through the configured passkey."
                ) {}
            }
        }
    }
    }

    if (showAppLockSettingsAuth) {
        AppLockSettingsPasswordDialog(
            onDismiss = { showAppLockSettingsAuth = false },
            onForgotPassword = ::resetAppLockWithDeviceCredential,
            onVerified = {
                showAppLockSettingsAuth = false
                showAppLockSettingsPage = true
            }
        )
    }

    appLockDialog?.let { mode ->
        AppLockCredentialDialog(
            mode = mode,
            onDismiss = { appLockDialog = null },
            onSubmit = { current, password, confirmation ->
                submitAppLock(mode, current, password, confirmation)
            }
        )
    }

    disableConfirmationPassword?.let { credential ->
        AlertDialog(
            onDismissRequest = {
                credential.fill('\u0000')
                disableConfirmationPassword = null
            },
            title = { Text("Disable App Lock?") },
            text = { Text("Your password was verified. Disabling App Lock will remove access protection but will not delete reminders or backups.") },
            confirmButton = {
                TextButton(onClick = {
                    disableConfirmationPassword = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            try {
                                AppLockManager.disable(context, credential)
                                Result.success(Unit)
                            } catch (failure: Exception) {
                                Result.failure(failure)
                            } finally {
                                credential.fill('\u0000')
                            }
                        }
                        result.fold(
                            onSuccess = {
                                appLockEnabled = false
                                AppLockSession.unlock()
                                securityMessage = "App Lock is disabled."
                            },
                            onFailure = { failure ->
                                securityMessage = failure.message ?: "Could not disable App Lock."
                            }
                        )
                    }
                }) { Text("Disable") }
            },
            dismissButton = {
                TextButton(onClick = {
                    credential.fill('\u0000')
                    disableConfirmationPassword = null
                }) { Text("Cancel") }
            }
        )
    }

    securityMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { securityMessage = null },
            title = { Text("Security & Privacy") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { securityMessage = null }) { Text("OK") } }
        )
    }

    if (showPrivacy) {
        AlertDialog(onDismissRequest = { showPrivacy = false }, title = { Text("Privacy Policy") }, text = { Text("MyTick stores reminders and preferences locally on this device. It does not collect analytics, send reminder data to a server, or use advertising services. Android permission settings control notifications, alarms, and system audio.") }, confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("Close") } })
    }
    if (showTerms) {
        AlertDialog(onDismissRequest = { showTerms = false }, title = { Text("Terms & Conditions") }, text = { Text("MyTick is provided for personal reminder management. The user is responsible for keeping important deadlines backed up and checking Android battery, notification, exact alarm, and full-screen permission settings. Device or operating-system restrictions can affect alarm delivery.") }, confirmButton = { TextButton(onClick = { showTerms = false }) { Text("Close") } })
    }
    if (showSupport) {
        AlertDialog(onDismissRequest = { showSupport = false }, title = { Text("Contact / Support") }, text = { Text("For support, use the app-store listing or the release channel that provided this build. Include your app version, Android version, and a short description of the issue. MyTick does not collect personal or diagnostic data automatically.") }, confirmButton = { TextButton(onClick = { showSupport = false }) { Text("Close") } })
    }

}

@Composable
fun SettingsCard(
    title: String?,
    infoDescription: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = appElevatedSurfaceColor(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    infoDescription?.let {
                        Spacer(Modifier.width(6.dp))
                        SettingsInfoButton(it, title)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            content()
        }
    }
}

@Composable
private fun SettingsLabelWithInfo(label: String, infoDescription: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        SettingsInfoButton(infoDescription, label)
    }
}

@Composable
private fun SettingsInfoButton(infoDescription: String, title: String = "Information") {
    var showInfo by remember { mutableStateOf(false) }
    IconButton(onClick = { showInfo = true }, modifier = Modifier.size(36.dp)) {
        Surface(
            modifier = Modifier.size(28.dp),
            shape = androidx.compose.foundation.shape.CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = title,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            containerColor = appElevatedSurfaceColor(),
            title = { Text(title) },
            text = { Text(infoDescription) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("Close") }
            }
        )
    }
}

private enum class AppLockDialogMode { ENABLE, CHANGE, DISABLE }

@Composable
private fun AppLockCredentialDialog(
    mode: AppLockDialogMode,
    onDismiss: () -> Unit,
    onSubmit: (current: CharArray?, password: CharArray?, confirmation: CharArray?) -> Unit
) {
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    val title = when (mode) {
        AppLockDialogMode.ENABLE -> "Set App Lock Password"
        AppLockDialogMode.CHANGE -> "Change App Lock Password"
        AppLockDialogMode.DISABLE -> "Verify App Lock Password"
    }

    AlertDialog(
        onDismissRequest = {
            current = ""
            password = ""
            confirmation = ""
            onDismiss()
        },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != AppLockDialogMode.ENABLE) {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it; validationError = null },
                        label = { Text("Current password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (mode != AppLockDialogMode.DISABLE) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; validationError = null },
                        label = { Text(if (mode == AppLockDialogMode.CHANGE) "New password" else "Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it; validationError = null },
                        label = { Text("Confirm password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (mode == AppLockDialogMode.DISABLE) {
                    if (current.isEmpty()) {
                        validationError = "Enter your current password."
                    } else {
                        onSubmit(current.toCharArray(), null, null)
                    }
                } else if (password.isEmpty() || confirmation.isEmpty()) {
                    validationError = "Enter and confirm the password."
                } else {
                    onSubmit(
                        if (mode == AppLockDialogMode.CHANGE) current.toCharArray() else null,
                        password.toCharArray(),
                        confirmation.toCharArray()
                    )
                }
                current = ""
                password = ""
                confirmation = ""
            }) { Text(if (mode == AppLockDialogMode.DISABLE) "Verify" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = {
                current = ""
                password = ""
                confirmation = ""
                onDismiss()
            }) { Text("Cancel") }
        }
    )
}

@Composable
fun SettingsToggle(
    label: String,
    checked: Boolean,
    infoDescription: String? = null,
    onChecked: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        infoDescription?.let { SettingsInfoButton(it) }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

internal fun isFutureSchedule(scheduledAt: Long, now: Long = System.currentTimeMillis()) = scheduledAt > now

internal fun clockDialLabelAngle(mode: String, index: Int, use24Hour: Boolean): Float =
    if (mode == "MINUTE") index * 30f else index * if (use24Hour) 15f else 30f

internal fun clockDialSelection(mode: String, angleDegrees: Float, use24Hour: Boolean): Int =
    if (mode == "HOUR") {
        val step = if (use24Hour) 15f else 30f
        val count = if (use24Hour) 24 else 12
        ((round(angleDegrees / step).toInt() % count) + count) % count
    } else {
        ((round(angleDegrees / 6f).toInt() % 60) + 60) % 60
    }

internal fun clockDialHourForRing(angleDegrees: Float, innerRing: Boolean): Int =
    clockDialSelection("HOUR", angleDegrees, use24Hour = false) + if (innerRing) 12 else 0

internal fun clockDialDisplayHour(hour: Int): Int = if (hour > 12) hour - 12 else hour

internal fun shortestClockHandTarget(currentAngle: Float, targetAngle: Float): Float {
    val delta = ((targetAngle - currentAngle + 540f) % 360f) - 180f
    return currentAngle + delta
}

internal fun parseManualTime(text: String, use24Hour: Boolean): Pair<Int, Int>? {
    val clean = text.trim().uppercase(Locale.US)
    return if (use24Hour) {
        Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(clean)?.let {
            val hour = it.groupValues[1].toIntOrNull() ?: return null
            val minute = it.groupValues[2].toIntOrNull() ?: return null
            if (hour in 0..23 && minute in 0..59) hour to minute else null
        }
    } else {
        Regex("^(\\d{1,2}):(\\d{2})\\s*(AM|PM)$").matchEntire(clean)?.let {
            val value = it.groupValues[1].toIntOrNull() ?: return null
            val minute = it.groupValues[2].toIntOrNull() ?: return null
            val isPm = it.groupValues[3] == "PM"
            if (value in 1..12 && minute in 0..59) {
                val hour = (value % 12) + if (isPm) 12 else 0
                hour to minute
            } else null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClockDial(
    timeState: TimePickerState,
    use24Hour: Boolean,
    mode: String,
    period: String,
    onTimeSelected: (Int, Int) -> Unit,
    onHourSelected: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val onPrimary = colors.onPrimary
    val onSurface = colors.onSurface
    val dialFill = colors.surfaceVariant.copy(alpha = 0.55f)
    val ringColor = primary.copy(alpha = 0.5f)
    val initialHandAngle = if (mode == "HOUR") timeState.hour % 12 * 30f else timeState.minute * 6f
    val handAngle = remember { Animatable(initialHandAngle) }
    val latestOnTimeSelected by rememberUpdatedState(onTimeSelected)
    val latestOnHourSelected by rememberUpdatedState(onHourSelected)
    LaunchedEffect(mode, timeState.hour, timeState.minute) {
        if (mode == "HOUR") {
            val targetAngle = timeState.hour % 12 * 30f
            handAngle.animateTo(
                shortestClockHandTarget(handAngle.value, targetAngle),
                animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing)
            )
        }
    }
    Canvas(Modifier.fillMaxWidth().height(350.dp).pointerInput(mode, use24Hour, period.takeUnless { use24Hour }) {
        fun updateFromPosition(offset: androidx.compose.ui.geometry.Offset) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val angle = ((atan2(offset.y - centerY, offset.x - centerX) * 180f / PI.toFloat()) + 90f + 360f) % 360f
            if (mode == "HOUR") {
                val distance = hypot(offset.x - centerX, offset.y - centerY)
                val outerRadius = minOf(size.width, size.height).toFloat() / 2f - 18.dp.toPx()
                val markerRadius = 18.dp.toPx()
                val innerRadius = outerRadius - markerRadius * 2f
                val selected = if (use24Hour) {
                    val innerLabelRadius = innerRadius - markerRadius
                    val outerLabelRadius = outerRadius - markerRadius
                    clockDialHourForRing(angle, distance < (innerLabelRadius + outerLabelRadius) / 2f)
                } else {
                    clockDialSelection(mode, angle, use24Hour = false)
                }
                timeState.hour = if (use24Hour) selected else (selected % 12) + if (period == "PM") 12 else 0
                latestOnTimeSelected(timeState.hour, timeState.minute)
            } else {
                timeState.minute = clockDialSelection(mode, angle, use24Hour)
                latestOnTimeSelected(timeState.hour, timeState.minute)
            }
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val dragStart = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                change.consume()
            }
            if (dragStart == null) {
                updateFromPosition(down.position)
                if (mode == "HOUR") latestOnHourSelected()
            } else {
                updateFromPosition(dragStart.position)
                drag(dragStart.id) { change ->
                    updateFromPosition(change.position)
                    change.consume()
                }
                if (mode == "HOUR") latestOnHourSelected()
            }
        }
    }) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val outerRadius = size.minDimension / 2f - 18.dp.toPx()
        val markerRadius = 18.dp.toPx()
        val innerRadius = outerRadius - markerRadius * 2f
        val innerLabelsRadius = innerRadius - markerRadius
        val outerLabelsRadius = outerRadius - markerRadius
        val doubleHourDial = mode == "HOUR" && use24Hour

        drawCircle(color = dialFill, radius = outerRadius)
        drawCircle(color = ringColor, radius = outerRadius, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        if (doubleHourDial) {
            drawCircle(color = colors.surface, radius = innerRadius)
            drawCircle(color = ringColor.copy(alpha = 0.85f), radius = innerRadius, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }

        val selectedAngle = if (mode == "HOUR") {
            (handAngle.value - 90f) * PI.toFloat() / 180f
        } else {
            (timeState.minute * 6f - 90f) * PI.toFloat() / 180f
        }
        val selectedLabelRadius = if (doubleHourDial && timeState.hour >= 12) innerLabelsRadius else outerLabelsRadius
        val handEndX = centerX + cos(selectedAngle) * selectedLabelRadius
        val handEndY = centerY + sin(selectedAngle) * selectedLabelRadius
        val directionX = cos(selectedAngle)
        val directionY = sin(selectedAngle)
        val perpendicularX = -directionY
        val perpendicularY = directionX
        val handBaseX = centerX + directionX * 13.dp.toPx()
        val handBaseY = centerY + directionY * 13.dp.toPx()
        val handPath = androidx.compose.ui.graphics.Path().apply {
            moveTo(handBaseX + perpendicularX * 6.dp.toPx(), handBaseY + perpendicularY * 6.dp.toPx())
            lineTo(handEndX + perpendicularX * 1.8.dp.toPx(), handEndY + perpendicularY * 1.8.dp.toPx())
            lineTo(handEndX, handEndY)
            lineTo(handEndX - perpendicularX * 1.8.dp.toPx(), handEndY - perpendicularY * 1.8.dp.toPx())
            lineTo(handBaseX - perpendicularX * 6.dp.toPx(), handBaseY - perpendicularY * 6.dp.toPx())
            close()
        }
        drawPath(
            path = handPath,
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(primary.copy(alpha = 0.65f), primary),
                start = androidx.compose.ui.geometry.Offset(handBaseX, handBaseY),
                end = androidx.compose.ui.geometry.Offset(handEndX, handEndY)
            )
        )
        drawCircle(color = colors.surface, radius = 19.dp.toPx(), center = androidx.compose.ui.geometry.Offset(centerX, centerY))
        drawCircle(color = primary, radius = 15.dp.toPx(), center = androidx.compose.ui.geometry.Offset(centerX, centerY))

        val paint = Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            textSize = 15.dp.toPx()
            typeface = Typeface.DEFAULT_BOLD
        }
        val values = if (mode == "HOUR") {
            if (use24Hour) (0..23).toList() else listOf(12, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        } else (0..55 step 5).toList()
        val selectedLabel = if (use24Hour) timeState.hour
        else (timeState.hour % 12).let { if (it == 0) 12 else it }
        values.forEachIndexed { index, value ->
            val angleDegrees = if (doubleHourDial) value % 12 * 30f else clockDialLabelAngle(mode, index, use24Hour)
            val angle = (angleDegrees - 90f) * PI.toFloat() / 180f
            val labelRadius = if (doubleHourDial && value >= 12) innerLabelsRadius else outerLabelsRadius
            val x = centerX + cos(angle) * labelRadius
            val y = centerY + sin(angle) * labelRadius
            val canvas = drawContext.canvas.nativeCanvas
            val displayValue = if (doubleHourDial) clockDialDisplayHour(value) else value
            if (mode == "HOUR" && value == selectedLabel) {
                val markerWidth = 34.dp.toPx()
                val markerHeight = 36.dp.toPx()
                paint.color = primary.toArgb()
                paint.textSize = 14.dp.toPx()
                canvas.drawRoundRect(
                    android.graphics.RectF(
                        x - markerWidth / 2f,
                        y - markerHeight / 2f,
                        x + markerWidth / 2f,
                        y + markerHeight / 2f
                    ),
                    markerWidth / 2f,
                    markerHeight / 2f,
                    paint
                )
                paint.color = onPrimary.toArgb()
                paint.textSize = 12.dp.toPx()
                canvas.drawText("%02d".format(Locale.US, displayValue), x, y - 2.dp.toPx(), paint)
                if (doubleHourDial) {
                    paint.textSize = 7.dp.toPx()
                    canvas.drawText(if (value < 12) "AM" else "PM", x, y + 12.dp.toPx(), paint)
                }
            } else {
                paint.color = onSurface.toArgb()
                paint.textSize = 15.dp.toPx()
                val label = if (mode == "MINUTE" || use24Hour) "%02d".format(Locale.US, displayValue) else value.toString()
                canvas.drawText(label, x, y + paint.textSize / 3f, paint)
            }
        }
        if (mode == "MINUTE") {
            val angle = (timeState.minute * 6f - 90f) * PI.toFloat() / 180f
            val x = centerX + cos(angle) * outerLabelsRadius
            val y = centerY + sin(angle) * outerLabelsRadius
            val markerWidth = 34.dp.toPx()
            val markerHeight = 36.dp.toPx()
            val canvas = drawContext.canvas.nativeCanvas
            paint.color = primary.toArgb()
            canvas.drawRoundRect(
                android.graphics.RectF(
                    x - markerWidth / 2f,
                    y - markerHeight / 2f,
                    x + markerWidth / 2f,
                    y + markerHeight / 2f
                ),
                markerWidth / 2f,
                markerHeight / 2f,
                paint
            )
            paint.color = onPrimary.toArgb()
            paint.textSize = 12.dp.toPx()
            canvas.drawText("%02d".format(Locale.US, timeState.minute), x, y + paint.textSize / 3f, paint)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualTimeDialog(initial: ZonedDateTime, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val use24Hour = true
    val timeState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = use24Hour)
    var period by remember { mutableStateOf(if (timeState.hour >= 12) "PM" else "AM") }
    var clockMode by remember { mutableStateOf("HOUR") }
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val onPrimary = colors.onPrimary
    val onSurface = colors.onSurface
    val displaySurface = colors.primaryContainer.copy(alpha = 0.72f)
    val secondarySurface = colors.surfaceVariant.copy(alpha = 0.55f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 18.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(38.dp), tint = primary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Select Time",
                        modifier = Modifier.weight(1f),
                        color = onSurface,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close time picker", tint = onSurface)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
                    color = displaySurface
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { clockMode = "HOUR" }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                            Text("%02d".format(Locale.US, clockDialDisplayHour(timeState.hour)), color = onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(":", color = onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { clockMode = "MINUTE" }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                            Text("%02d".format(Locale.US, timeState.minute), color = onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.width(2.dp).height(32.dp).background(primary.copy(alpha = 0.45f)))
                        Spacer(Modifier.width(12.dp))
                        Text(period, color = primary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                ClockDial(
                    timeState = timeState,
                    use24Hour = use24Hour,
                    mode = clockMode,
                    period = period,
                    onTimeSelected = { hour, _ -> period = if (hour >= 12) "PM" else "AM" },
                    onHourSelected = { clockMode = "MINUTE" }
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = secondarySurface)
                    ) {
                        Text("Cancel", color = onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { onConfirm(timeState.hour, timeState.minute) },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = onPrimary)
                    ) {
                        Text("OK", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

internal fun setManualTimeAtMinutePrecision(time: ZonedDateTime, hour: Int, minute: Int): ZonedDateTime =
    time.withHour(hour).withMinute(minute).withSecond(0).withNano(0)

@Composable
fun EditorSection(
    title: String,
    fullWidth: Boolean = false,
    highlighted: Boolean = false,
    iconHighlighted: Boolean = true,
    onIconClick: (() -> Unit)? = null,
    dividerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val icon = when (title) {
        "Reminder Date & Time" -> Icons.Default.CalendarMonth
        "Due Date (Optional)" -> Icons.Default.Event
        "Reminder Type" -> Icons.Default.Notifications
        "Priority" -> Icons.Default.Flag
        "Repeat" -> Icons.Default.Repeat
        "Sound & Vibration" -> Icons.Default.VolumeUp
        "Custom interval", "Interval Every", "Repeat every", "Monthly day", "Yearly date", "Repeat on", "Repeat end date (optional)" -> Icons.Default.Repeat
        else -> null
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 220.dp || fontScale > 1.15f ||
                title == "Repeat on"
        val sectionContent: @Composable ColumnScope.() -> Unit = {
            when {
                title.isBlank() || fullWidth -> content()
                compact -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        icon?.let { EditorIconTile(it, iconHighlighted, onIconClick) }
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    content()
                }
                else -> Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    icon?.let { EditorIconTile(it, iconHighlighted, onIconClick) }
                    Text(
                        title,
                        Modifier.weight(0.85f),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(Modifier.weight(1.55f), content = content)
                }
            }
        }

        Column(Modifier.fillMaxWidth()) {
            if (highlighted) {
                Surface(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
                ) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), content = sectionContent)
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    content = sectionContent
                )
            }
            if (title.isNotBlank()) {
                if (dividerAction == null) {
                    Spacer(Modifier.height(7.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                } else {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 7.dp).height(40.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        Surface(
                            color = appElevatedSurfaceColor(),
                            shape = androidx.compose.foundation.shape.CircleShape
                        ) {
                            dividerAction()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorIconTile(
    icon: ImageVector,
    highlighted: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier
            .size(34.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EditorFieldRow(
    label: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        EditorIconTile(icon, highlighted = true)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
private fun ReminderDateTimeButton(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(2.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun ReminderDateTimePickerRow(
    dateText: String,
    timeText: String,
    compact: Boolean,
    timeEnabled: Boolean = true,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit
) {
    if (compact) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReminderDateTimeButton(dateText, Icons.Default.CalendarMonth, Modifier.fillMaxWidth(), onDateClick)
            ReminderDateTimeButton(timeText, Icons.Default.AccessTime, Modifier.fillMaxWidth(), onTimeClick, timeEnabled)
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReminderDateTimeButton(dateText, Icons.Default.CalendarMonth, Modifier.weight(1f), onDateClick)
            ReminderDateTimeButton(timeText, Icons.Default.AccessTime, Modifier.weight(1f), onTimeClick, timeEnabled)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactRepeatNumberField(
    value: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    onValueChange: (String) -> Unit
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    var fieldValue by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    LaunchedEffect(value) {
        if (fieldValue.text != value) {
            fieldValue = TextFieldValue(value, TextRange(value.length))
        }
    }
    androidx.compose.foundation.text.BasicTextField(
        value = fieldValue,
        onValueChange = { updatedValue ->
            val filteredText = updatedValue.text.filter(Char::isDigit)
            val selection = if (filteredText == value) {
                TextRange(filteredText.length)
            } else {
                val selectionStart = updatedValue.text.take(updatedValue.selection.start).count(Char::isDigit)
                val selectionEnd = updatedValue.text.take(updatedValue.selection.end).count(Char::isDigit)
                TextRange(selectionStart, selectionEnd)
            }
            fieldValue = TextFieldValue(filteredText, selection)
            onValueChange(filteredText)
        },
        modifier = modifier.heightIn(min = 44.dp).onFocusChanged { focusState ->
            if (focusState.isFocused) {
                fieldValue = fieldValue.copy(selection = TextRange(fieldValue.text.length))
            }
        },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        singleLine = true,
        interactionSource = interactionSource,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = fieldValue.text,
                innerTextField = innerTextField,
                enabled = true,
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
                interactionSource = interactionSource,
                isError = isError,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    )
}

@Composable
internal fun ThemedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val positionProvider = remember(density) { ThemedDropdownPositionProvider(density) }
    val bubbleShape = remember(density, positionProvider) {
        val corner = with(density) { 16.dp.toPx() }
        val tailHeight = with(density) { 8.dp.toPx() }
        val tailWidth = with(density) { 14.dp.toPx() }
        GenericShape { size, _ ->
            val center = positionProvider.arrowCenter.coerceIn(
                corner + tailWidth / 2f,
                (size.width - corner - tailWidth / 2f).coerceAtLeast(corner + tailWidth / 2f)
            )
            val bodyTop = if (positionProvider.arrowAtTop) tailHeight else 0f
            val bodyBottom = if (positionProvider.arrowAtTop) size.height else size.height - tailHeight
            moveTo(corner, bodyTop)
            if (positionProvider.arrowAtTop) {
                lineTo(center - tailWidth / 2f, bodyTop)
                lineTo(center, 0f)
                lineTo(center + tailWidth / 2f, bodyTop)
            }
            lineTo(size.width - corner, bodyTop)
            quadraticTo(size.width, bodyTop, size.width, bodyTop + corner)
            lineTo(size.width, bodyBottom - corner)
            quadraticTo(size.width, bodyBottom, size.width - corner, bodyBottom)
            if (!positionProvider.arrowAtTop) {
                lineTo(center + tailWidth / 2f, bodyBottom)
                lineTo(center, size.height)
                lineTo(center - tailWidth / 2f, bodyBottom)
            }
            lineTo(corner, bodyBottom)
            quadraticTo(0f, bodyBottom, 0f, bodyBottom - corner)
            lineTo(0f, bodyTop + corner)
            quadraticTo(0f, bodyTop, corner, bodyTop)
            close()
        }
    }
    if (expanded) Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        Surface(
            modifier = modifier.width(IntrinsicSize.Max).widthIn(max = 320.dp),
            shape = bubbleShape,
            color = appElevatedSurfaceColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 4.dp
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState())
            ) {
                Spacer(Modifier.height(8.dp))
                content()
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

private class ThemedDropdownPositionProvider(density: Density) : PopupPositionProvider {
    private val margin = with(density) { 8.dp.roundToPx() }
    private val corner = with(density) { 16.dp.toPx() }
    private val tailWidth = with(density) { 14.dp.toPx() }
    var arrowAtTop = false
    var arrowCenter = 0f

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val belowSpace = windowSize.height - anchorBounds.bottom - margin
        val aboveSpace = anchorBounds.top - margin
        arrowAtTop = popupContentSize.height <= belowSpace || belowSpace >= aboveSpace

        val preferredLeft = if (layoutDirection == LayoutDirection.Ltr) {
            anchorBounds.left
        } else {
            anchorBounds.right - popupContentSize.width
        }
        val maxLeft = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
        val left = preferredLeft.coerceIn(margin, maxLeft)
        val anchorCenter = (anchorBounds.left + anchorBounds.right) / 2f
        val requestedArrowCenter = anchorCenter - left
        val minArrowCenter = corner + tailWidth / 2f
        val maxArrowCenter = popupContentSize.width - minArrowCenter
        arrowCenter = if (maxArrowCenter >= minArrowCenter) {
            requestedArrowCenter.coerceIn(minArrowCenter, maxArrowCenter)
        } else {
            popupContentSize.width / 2f
        }

        val requestedTop = if (arrowAtTop) anchorBounds.bottom else anchorBounds.top - popupContentSize.height
        val maxTop = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
        val top = requestedTop.coerceIn(margin, maxTop)
        return IntOffset(left, top)
    }
}

@Composable
private fun EditorSelectionDropdown(
    value: String,
    modifier: Modifier = Modifier,
    accessibilityLabel: String = value,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier) {
        OutlinedButton(
            onClick = { onExpandedChange(true) },
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = 44.dp)
                .semantics { contentDescription = accessibilityLabel },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(value, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        ThemedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.widthIn(min = maxWidth).heightIn(max = 240.dp),
            content = menuContent
        )
    }
}

@Composable
internal fun StyledDropdownMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null
) {
    val selectedColor = MaterialTheme.colorScheme.primaryContainer
    val selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
    DropdownMenuItem(
        text = {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) selectedContentColor else MaterialTheme.colorScheme.onSurface
            )
        },
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) selectedColor else Color.Transparent),
        leadingIcon = if (icon == null) null else {
            {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        },
        trailingIcon = if (selected) {
            {
                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        } else null,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
internal fun StyledDropdownDivider() {
    HorizontalDivider(
        Modifier.padding(horizontal = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditReminderDialog(reminder: ReminderEntity?, initialDate: LocalDate? = null, existingReminders: List<ReminderEntity> = emptyList(), onDismiss: () -> Unit, onSave: (ReminderEntity) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE) }
    val zone = ZoneId.systemDefault()
    val initial = reminder?.scheduledAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        ?: defaultReminderDateTime(Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone), initialDate)
    var title by remember { mutableStateOf(reminder?.title ?: "") }
    var description by remember { mutableStateOf(reminder?.description ?: "") }
    var dateTime by remember { mutableStateOf(initial) }
    var dueDateTime by remember { mutableStateOf(reminder?.dueAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }) }
    var dueDateEnabled by remember { mutableStateOf(reminder?.dueAt != null) }
    var showAdditionalOptions by remember { mutableStateOf(false) }
    var alarmType by remember { mutableStateOf(reminder?.alarmType ?: (prefs.getString("default_alarm_type", "LOUD_ALARM") ?: "LOUD_ALARM")) }
    var priority by remember { mutableStateOf(reminder?.priority ?: "DEFAULT") }
    var recurrence by remember { mutableStateOf(if (reminder?.recurrenceType?.startsWith("CUSTOM_") == true) "CUSTOM" else reminder?.recurrenceType ?: "NONE") }
    var repeatEnabled by remember { mutableStateOf(!reminder?.recurrenceType.isNullOrBlank() && reminder?.recurrenceType != "NONE") }
    var repeatEndEnabled by remember { mutableStateOf(reminder?.repeatUntil != null) }
    var customRepeatUnit by remember { mutableStateOf(reminder?.recurrenceType?.substringAfter("CUSTOM_", "DAYS") ?: "DAYS") }
    var intervalInput by remember { mutableStateOf((reminder?.interval ?: 1).toString()) }
    var monthlyDay by remember { mutableIntStateOf(reminder?.monthlyDay ?: dateTime.dayOfMonth.coerceIn(1, 31)) }
    var monthlyDaySet by remember { mutableStateOf(reminder?.monthlyDaySet ?: false) }
    var yearlyMonth by remember { mutableIntStateOf(reminder?.yearlyMonth ?: dateTime.monthValue) }
    var yearlyDay by remember { mutableIntStateOf(reminder?.yearlyDay ?: dateTime.dayOfMonth.coerceIn(1, 31)) }
    var yearlyDateSet by remember { mutableStateOf(reminder?.yearlyDateSet ?: false) }
    var selectedWeekdays by remember { mutableStateOf(reminder?.weekdays?.split(",")?.filter(String::isNotBlank)?.toSet() ?: emptySet()) }
    var repeatUntil by remember { mutableStateOf(reminder?.repeatUntil) }
    var vibration by remember { mutableStateOf(reminder?.vibrationEnabled ?: prefs.getBoolean("vibration", true)) }
    var sound by remember { mutableStateOf(reminder?.soundEnabled ?: prefs.getBoolean("default_sound", true)) }
    var ringtoneUri by remember { mutableStateOf(reminder?.ringtoneUri ?: prefs.getString("default_ringtone_uri", null)) }
    var titleError by remember { mutableStateOf(false) }
    var duplicateError by remember { mutableStateOf(false) }
    var timeError by remember { mutableStateOf(false) }
    var dueError by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var showDueDate by remember { mutableStateOf(false) }
    var showDueTime by remember { mutableStateOf(false) }
    var showRepeatEndDate by remember { mutableStateOf(false) }
    var showCustomRepeatUnits by remember { mutableStateOf(false) }
    var showRepeatOptions by remember { mutableStateOf(false) }
    var showMonthlyDayOptions by remember { mutableStateOf(false) }
    var showYearlyMonthOptions by remember { mutableStateOf(false) }
    var showYearlyDayOptions by remember { mutableStateOf(false) }
    var showAlarmTypeOptions by remember { mutableStateOf(false) }
    var showPriorityOptions by remember { mutableStateOf(false) }
    var repeatEndError by remember { mutableStateOf(false) }
    var weekdayError by remember { mutableStateOf(false) }
    var intervalError by remember { mutableStateOf(false) }
    val interval = intervalInput.toIntOrNull()?.coerceIn(1, 365) ?: 1
    val use24Hour = AppPreferencesState.use24Hour.value
    val timePattern = if (use24Hour) "HH:mm" else "h:mm a"
    val datePattern = AppPreferencesState.datePattern.value
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val enlargedFont = fontScale > 1.15f
    val repeatInlineThreshold = 180.dp * fontScale

    LaunchedEffect(recurrence, customRepeatUnit, selectedWeekdays, dateTime) {
        val isWeekly = recurrence == "WEEKLY" || (recurrence == "CUSTOM" && customRepeatUnit == "WEEKS")
        if (isWeekly && selectedWeekdays.isNotEmpty()) {
            val days = selectedWeekdays.mapNotNull { value ->
                runCatching { DayOfWeek.valueOf(value.uppercase()) }.getOrNull()
            }.toSet()
            val alignedDate = RecurrenceEngine.nextSelectedWeekday(dateTime.toLocalDate(), days)
            if (alignedDate != dateTime.toLocalDate()) {
                dateTime = alignedDate.atTime(dateTime.toLocalTime()).atZone(zone)
            }
        }
    }

    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ringtoneUri = result.data?.pickedRingtoneUri()?.toString()
        }
    }
    val ringtoneName = remember(ringtoneUri) {
        ringtoneUri?.let { RingtoneManager.getRingtone(context, Uri.parse(it))?.getTitle(context) } ?: "System default alarm"
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (reminder == null) "Add Reminder" else "Edit Reminder",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (reminder == null) "Create a new reminder" else "Update your reminder",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                    Surface(
                        Modifier.align(Alignment.BottomEnd).size(24.dp),
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
            Surface(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                shape = RoundedCornerShape(24.dp),
                color = appElevatedSurfaceColor(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { EditorSection("", fullWidth = true) {
                EditorFieldRow("Reminder Title *", Icons.Default.Edit) {
                    OutlinedTextField(title, { title = it.take(120); titleError = false; duplicateError = false }, Modifier.fillMaxWidth(), placeholder = { Text("Enter reminder title") }, isError = titleError || duplicateError, supportingText = if (titleError) { { Text("A title is required") } } else null, singleLine = true)
                    if (duplicateError) Text("An active reminder with this title and schedule already exists.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                EditorFieldRow("Description", Icons.Default.Description) {
                    OutlinedTextField(description, { description = it.take(4000) }, Modifier.fillMaxWidth(), placeholder = { Text("Add description (optional)") }, minLines = 3)
                }
            } }
            item { EditorSection("Reminder Date & Time") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    ReminderDateTimePickerRow(
                        dateText = dateTime.format(DateTimeFormatter.ofPattern(datePattern)),
                        timeText = dateTime.format(DateTimeFormatter.ofPattern(timePattern)),
                        compact = maxWidth < 175.dp * fontScale || enlargedFont,
                        onDateClick = { showDate = true },
                        onTimeClick = { showTime = true }
                    )
                }
                if (timeError) Text("Reminder time must be in the future", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            } }
            item { EditorSection(
                "Due Date (Optional)",
                iconHighlighted = dueDateEnabled,
                onIconClick = {
                    dueDateEnabled = !dueDateEnabled
                    if (!dueDateEnabled) {
                        dueDateTime = null
                        dueError = false
                    }
                },
                dividerAction = {
                    IconButton(
                        onClick = { showAdditionalOptions = !showAdditionalOptions },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (showAdditionalOptions) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (showAdditionalOptions) {
                                "Hide additional reminder options"
                            } else {
                                "Show additional reminder options"
                            }
                        )
                    }
                }
            ) {
                if (dueDateEnabled) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        ReminderDateTimePickerRow(
                            dateText = dueDateTime?.format(DateTimeFormatter.ofPattern(datePattern)) ?: "Select date",
                            timeText = dueDateTime?.format(DateTimeFormatter.ofPattern(timePattern)) ?: "Select time",
                            compact = maxWidth < 175.dp * fontScale || enlargedFont,
                            timeEnabled = dueDateTime != null,
                            onDateClick = { showDueDate = true },
                            onTimeClick = { if (dueDateTime != null) showDueTime = true }
                        )
                    }
                }
                if (dueDateEnabled && dueError) Text("Due date and time cannot be earlier than the reminder schedule.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                if (dueDateEnabled && dueDateTime != null) TextButton(onClick = { dueDateTime = null; dueError = false }) { Text("Clear due date") }
            } }
            if (showAdditionalOptions) item { EditorSection("Reminder Type") {
                EditorSelectionDropdown(
                    value = if (alarmType == "LOUD_ALARM") "Alarm" else "Notification",
                    accessibilityLabel = "Reminder Type",
                    modifier = Modifier.fillMaxWidth(),
                    expanded = showAlarmTypeOptions,
                    onExpandedChange = { showAlarmTypeOptions = it }
                ) {
                    listOf("NOTIFICATION" to "Notification", "LOUD_ALARM" to "Alarm").forEachIndexed { index, (value, label) ->
                        StyledDropdownMenuItem(
                            label = label,
                            selected = alarmType == value,
                            onClick = { alarmType = value; showAlarmTypeOptions = false },
                            icon = if (value == "LOUD_ALARM") Icons.Default.NotificationsActive else Icons.Default.Notifications
                        )
                        if (index == 0) StyledDropdownDivider()
                    }
                }
            } }
            if (showAdditionalOptions) item { EditorSection("Priority") {
                EditorSelectionDropdown(
                    value = when (priority) { "HIGH" -> "High"; "LOW" -> "Low"; else -> "Medium" },
                    accessibilityLabel = "Priority",
                    modifier = Modifier.fillMaxWidth(),
                    expanded = showPriorityOptions,
                    onExpandedChange = { showPriorityOptions = it }
                ) {
                    listOf("HIGH" to "High", "DEFAULT" to "Medium", "LOW" to "Low").forEachIndexed { index, (value, label) ->
                        StyledDropdownMenuItem(
                            label = label,
                            selected = priority == value,
                            onClick = { priority = value; showPriorityOptions = false },
                            icon = Icons.Default.Flag
                        )
                        if (index < 2) StyledDropdownDivider()
                    }
                }
            } }
            if (showAdditionalOptions) item { EditorSection(
                "Repeat",
                iconHighlighted = repeatEnabled,
                onIconClick = {
                    repeatEnabled = !repeatEnabled
                    if (!repeatEnabled) {
                        recurrence = "NONE"
                        repeatUntil = null
                        repeatEndEnabled = false
                        showRepeatOptions = false
                    }
                }
            ) {
                if (!repeatEnabled) return@EditorSection
                val repeatOptions = listOf(
                    "NONE" to "None",
                    "DAILY" to "Daily",
                    "WEEKLY" to "Weekly",
                    "MONTHLY" to "Monthly",
                    "YEARLY" to "Yearly",
                    "CUSTOM" to "Custom"
                )
                BoxWithConstraints {
                    OutlinedButton(
                        onClick = { showRepeatOptions = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            when (recurrence) {
                                "NONE" -> "None"
                                "DAILY" -> "Daily"
                                "WEEKLY" -> "Weekly"
                                "MONTHLY" -> "Monthly"
                                "YEARLY" -> "Yearly"
                                else -> "Custom"
                            },
                            Modifier.weight(1f)
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose repeat")
                    }
                    ThemedDropdownMenu(
                        expanded = showRepeatOptions,
                        onDismissRequest = { showRepeatOptions = false },
                        modifier = Modifier.widthIn(min = maxWidth).heightIn(max = 340.dp)
                    ) {
                        repeatOptions.forEachIndexed { index, (value, label) ->
                            val selected = recurrence == value
                            val icon = when (value) {
                                "NONE" -> Icons.Default.Block
                                "DAILY" -> Icons.Default.CalendarToday
                                "WEEKLY" -> Icons.Default.DateRange
                                "MONTHLY" -> Icons.Default.CalendarMonth
                                "YEARLY" -> Icons.Default.Event
                                else -> Icons.Default.Repeat
                            }
                            StyledDropdownMenuItem(
                                label = label,
                                selected = selected,
                                onClick = {
                                    recurrence = value
                                    if (value == "DAILY") intervalError = false
                                    if (value == "WEEKLY" && selectedWeekdays.isEmpty()) selectedWeekdays = setOf(dateTime.dayOfWeek.name)
                                    showRepeatOptions = false
                                },
                                icon = icon
                            )
                            if (index < repeatOptions.lastIndex) StyledDropdownDivider()
                        }
                    }
                }
            } }
            if (showAdditionalOptions && repeatEnabled && recurrence == "CUSTOM") item { EditorSection("Interval Every", iconHighlighted = repeatEnabled) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val chooseUnit: @Composable (Boolean) -> Unit = { fillWidth ->
                        EditorSelectionDropdown(
                            value = customRepeatUnit.lowercase().replaceFirstChar { it.uppercase() },
                            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(112.dp),
                            expanded = showCustomRepeatUnits,
                            onExpandedChange = { showCustomRepeatUnits = it }
                        ) {
                            val units = listOf("DAYS", "WEEKS", "MONTHS", "YEARS")
                            units.forEachIndexed { index, unit ->
                                val icon = when (unit) {
                                    "DAYS" -> Icons.Default.CalendarToday
                                    "WEEKS" -> Icons.Default.DateRange
                                    "MONTHS" -> Icons.Default.CalendarMonth
                                    else -> Icons.Default.Event
                                }
                                StyledDropdownMenuItem(
                                    label = unit.lowercase().replaceFirstChar { it.uppercase() },
                                    selected = customRepeatUnit == unit,
                                    onClick = { customRepeatUnit = unit; showCustomRepeatUnits = false },
                                    icon = icon
                                )
                                if (index < units.lastIndex) StyledDropdownDivider()
                            }
                        }
                    }
                    if (maxWidth < repeatInlineThreshold * 0.75f) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompactRepeatNumberField(intervalInput, Modifier.fillMaxWidth(), isError = intervalError) {
                                intervalInput = it.take(3).let { text -> text.toIntOrNull()?.coerceIn(1, 365)?.toString() ?: text }
                                intervalError = false
                            }
                            chooseUnit(true)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CompactRepeatNumberField(intervalInput, Modifier.weight(1f), isError = intervalError) {
                                intervalInput = it.take(3).let { text -> text.toIntOrNull()?.coerceIn(1, 365)?.toString() ?: text }
                                intervalError = false
                            }
                            chooseUnit(false)
                        }
                    }
                }
                if (intervalError) Text("Enter a value between 1 and 365.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            } }
            if (showAdditionalOptions && repeatEnabled && (recurrence == "MONTHLY" || (recurrence == "CUSTOM" && customRepeatUnit == "MONTHS"))) item { EditorSection("Monthly day", iconHighlighted = repeatEnabled) {
                EditorSelectionDropdown(
                    value = monthlyDay.toString(),
                    accessibilityLabel = "Day $monthlyDay",
                    modifier = Modifier.fillMaxWidth(),
                    expanded = showMonthlyDayOptions,
                    onExpandedChange = { showMonthlyDayOptions = it }
                ) {
                    (1..31).forEachIndexed { index, day ->
                        StyledDropdownMenuItem(
                            label = day.toString(),
                            selected = monthlyDay == day,
                            onClick = {
                                monthlyDay = day
                                showMonthlyDayOptions = false
                            },
                            icon = Icons.Default.CalendarToday
                        )
                        if (index < 30) StyledDropdownDivider()
                    }
                }
            } }
            if (showAdditionalOptions && repeatEnabled && (recurrence == "YEARLY" || (recurrence == "CUSTOM" && customRepeatUnit == "YEARS"))) item { EditorSection("Yearly date", iconHighlighted = repeatEnabled) {
                val maxYearlyDay = Month.of(yearlyMonth).length(true)
                val monthMenuContent: @Composable ColumnScope.() -> Unit = {
                    Month.values().forEachIndexed { index, month ->
                        StyledDropdownMenuItem(
                            label = month.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()),
                            selected = yearlyMonth == month.value,
                            onClick = {
                                yearlyMonth = month.value
                                yearlyDay = yearlyDay.coerceAtMost(month.length(true))
                                showYearlyMonthOptions = false
                            },
                            icon = Icons.Default.CalendarMonth
                        )
                        if (index < Month.values().lastIndex) StyledDropdownDivider()
                    }
                }
                val dayMenuContent: @Composable ColumnScope.() -> Unit = {
                    (1..maxYearlyDay).forEachIndexed { index, day ->
                        StyledDropdownMenuItem(
                            label = day.toString(),
                            selected = yearlyDay == day,
                            onClick = {
                                yearlyDay = day
                                showYearlyDayOptions = false
                            },
                            icon = Icons.Default.CalendarToday
                        )
                        if (index < maxYearlyDay - 1) StyledDropdownDivider()
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val yearlyDateInlineThreshold = 160.dp * fontScale
                    val fields: @Composable RowScope.() -> Unit = {
                        EditorSelectionDropdown(
                            value = Month.of(yearlyMonth).getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()),
                            accessibilityLabel = "Month ${Month.of(yearlyMonth).getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())}",
                            modifier = Modifier.weight(1.2f),
                            expanded = showYearlyMonthOptions,
                            onExpandedChange = { showYearlyMonthOptions = it },
                            menuContent = monthMenuContent
                        )
                        EditorSelectionDropdown(
                            value = yearlyDay.toString(),
                            accessibilityLabel = "Day $yearlyDay",
                            modifier = Modifier.weight(0.8f),
                            expanded = showYearlyDayOptions,
                            onExpandedChange = { showYearlyDayOptions = it },
                            menuContent = dayMenuContent
                        )
                    }
                    if (maxWidth < yearlyDateInlineThreshold) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EditorSelectionDropdown(
                                value = Month.of(yearlyMonth).getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()),
                                accessibilityLabel = "Month ${Month.of(yearlyMonth).getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())}",
                                modifier = Modifier.fillMaxWidth(),
                                expanded = showYearlyMonthOptions,
                                onExpandedChange = { showYearlyMonthOptions = it },
                                menuContent = monthMenuContent
                            )
                            EditorSelectionDropdown(
                                value = yearlyDay.toString(),
                                accessibilityLabel = "Day $yearlyDay",
                                modifier = Modifier.fillMaxWidth(),
                                expanded = showYearlyDayOptions,
                                onExpandedChange = { showYearlyDayOptions = it },
                                menuContent = dayMenuContent
                            )
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = fields)
                    }
                }
            } }
            if (showAdditionalOptions && repeatEnabled && (recurrence == "WEEKLY" || (recurrence == "CUSTOM" && customRepeatUnit == "WEEKS"))) item { EditorSection("Repeat on", iconHighlighted = repeatEnabled) {
                val weekdayChipColors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val threeLetterWidth = maxOf(44.dp, 48.dp * fontScale)
                    val useThreeLetterLabels = maxWidth >= threeLetterWidth * 7 + 24.dp
                    val chipWidth = if (useThreeLetterLabels) threeLetterWidth else maxOf(36.dp, 40.dp * fontScale)
                    val maxItemsPerRow = ((maxWidth + 4.dp) / (chipWidth + 4.dp)).toInt().coerceIn(1, 7)
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        maxItemsInEachRow = maxItemsPerRow,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DayOfWeek.values().toList().forEach { day ->
                            val label = day.name.take(if (useThreeLetterLabels) 3 else 2)
                                .lowercase().replaceFirstChar { it.uppercase() }
                            FilterChip(
                                selected = day.name in selectedWeekdays,
                                onClick = {
                                    selectedWeekdays = if (day.name in selectedWeekdays) selectedWeekdays - day.name else selectedWeekdays + day.name
                                    weekdayError = false
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.width(chipWidth).heightIn(min = 40.dp),
                                colors = weekdayChipColors
                            )
                        }
                    }
                }
                if (selectedWeekdays.isEmpty() || weekdayError) Text("Select at least one weekday.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            } }
            if (showAdditionalOptions && repeatEnabled && recurrence != "NONE") item { EditorSection(
                "Repeat end date (optional)",
                iconHighlighted = repeatEndEnabled,
                onIconClick = {
                    repeatEndEnabled = !repeatEndEnabled
                    if (!repeatEndEnabled) {
                        repeatUntil = null
                        repeatEndError = false
                    }
                }
            ) {
                if (repeatEndEnabled) {
                    OutlinedButton(onClick = { showRepeatEndDate = true }, Modifier.fillMaxWidth()) {
                        Text(repeatUntil?.let { Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofPattern(datePattern)) } ?: "Select end date")
                    }
                    if (repeatEndError) Text("Repeat end date must be on or after the first reminder.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    if (repeatUntil != null) TextButton(onClick = { repeatUntil = null }) { Text("Clear end date") }
                }
            } }
            if (showAdditionalOptions && alarmType == "LOUD_ALARM") item { EditorSection("Sound & Vibration") {
                Box(Modifier.fillMaxWidth()) {
                    val soundChipColors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    val soundControls: @Composable RowScope.() -> Unit = {
                        FilterChip(
                            selected = sound,
                            onClick = { sound = !sound },
                            modifier = Modifier.heightIn(min = 44.dp),
                            label = { Text("Sound") },
                            colors = soundChipColors
                        )
                        FilterChip(
                            selected = vibration,
                            onClick = { vibration = !vibration },
                            modifier = Modifier.heightIn(min = 44.dp),
                            label = { Text("Vibration") },
                            colors = soundChipColors
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = soundControls)
                }
                if (sound) {
                    Spacer(Modifier.height(10.dp))
                    Surface(onClick = {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            ringtoneUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
                        }
                        ringtonePicker.launch(intent)
                    }, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = appElevatedSurfaceColor(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Ringtone", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            Text(ringtoneName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.ArrowDropDown, null)
                        }
                    }
                }
            } }
            }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) { Text("Cancel") }
                Button(onClick = {
        if (title.isBlank()) { titleError = true } else {
            val usesInterval = recurrence == "CUSTOM"
            val parsedInterval = intervalInput.toIntOrNull()?.takeIf { it in 1..365 }
            if (usesInterval && parsedInterval == null) {
                showAdditionalOptions = true
                intervalError = true
                return@Button
            }
            val savedInterval = if (recurrence == "DAILY") 1 else parsedInterval ?: interval
            val millis = dateTime.toInstant().toEpochMilli()
            if (!isFutureSchedule(millis)) {
                timeError = true
                return@Button
            }
            val dueMillis = dueDateTime?.toInstant()?.toEpochMilli()
            if (dueMillis != null && dueMillis < millis) {
                dueError = true
                return@Button
            }
            if ((recurrence == "WEEKLY" || (recurrence == "CUSTOM" && customRepeatUnit == "WEEKS")) && selectedWeekdays.isEmpty()) {
                showAdditionalOptions = true
                weekdayError = true
                return@Button
            }
            val repeatEndDate = repeatUntil?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            if (repeatEndDate != null && repeatEndDate.isBefore(dateTime.toLocalDate())) {
                showAdditionalOptions = true
                repeatEndError = true
                return@Button
            }
            val duplicateExists = existingReminders.any { existing ->
                existing.id != reminder?.id && existing.active && !existing.completed &&
                    existing.title.equals(title.trim(), ignoreCase = true) &&
                    Math.floorDiv(existing.scheduledAt, 60_000L) == Math.floorDiv(millis, 60_000L)
            }
            if (duplicateExists) {
                duplicateError = true
                return@Button
            }
            val id = reminder?.id ?: (System.currentTimeMillis() * 1000 + (0..999).random())
            val nowMillis = System.currentTimeMillis()
            val storedRecurrence = if (recurrence == "CUSTOM") "CUSTOM_$customRepeatUnit" else recurrence
            val storedWeekdays = DayOfWeek.values().filter { it.name in selectedWeekdays }.joinToString(",") { it.name }
            val storedMonthlyDaySet = recurrence == "MONTHLY" || (recurrence == "CUSTOM" && customRepeatUnit == "MONTHS")
            val storedYearlyDateSet = recurrence == "YEARLY" || (recurrence == "CUSTOM" && customRepeatUnit == "YEARS")
            val skippedDates = reminder?.takeIf {
                it.scheduledAt == millis &&
                    it.timezone == ZoneId.systemDefault().id &&
                    it.recurrenceType == storedRecurrence &&
                    it.interval == savedInterval &&
                    it.weekdays == storedWeekdays &&
                    it.monthlyDay == monthlyDay.coerceIn(1, 31) &&
                    it.monthlyDaySet == storedMonthlyDaySet &&
                    it.yearlyMonth == yearlyMonth.coerceIn(1, 12) &&
                    it.yearlyDay == yearlyDay.coerceIn(1, 31) &&
                    it.yearlyDateSet == storedYearlyDateSet &&
                    it.repeatUntil == repeatUntil
            }?.skippedOccurrenceDates.orEmpty()
            onSave(ReminderEntity(id = id, title = title.trim(), description = description.trim(), scheduledAt = millis, timezone = ZoneId.systemDefault().id, dueAt = dueMillis, alarmType = alarmType, notificationEnabled = alarmType != "NONE" && prefs.getBoolean("notifications_enabled", true), soundEnabled = sound, vibrationEnabled = vibration, ringtoneUri = ringtoneUri, priority = priority, recurrenceType = storedRecurrence, interval = savedInterval, weekdays = storedWeekdays, skippedOccurrenceDates = skippedDates, monthlyDay = monthlyDay.coerceIn(1, 31), monthlyDaySet = storedMonthlyDaySet, yearlyMonth = yearlyMonth.coerceIn(1, 12), yearlyDay = yearlyDay.coerceIn(1, 31), yearlyDateSet = storedYearlyDateSet, repeatUntil = repeatUntil, snoozeMinutes = reminder?.snoozeMinutes ?: prefs.getInt("snooze", 10), snoozedUntil = reminder?.snoozedUntil, snoozeCount = reminder?.snoozeCount ?: 0, createdAt = reminder?.createdAt ?: nowMillis, updatedAt = nowMillis, occurrenceCount = reminder?.occurrenceCount ?: 0, active = reminder?.active ?: true, completed = reminder?.completed ?: false, completedAt = reminder?.completedAt, completedOccurrenceCount = reminder?.completedOccurrenceCount ?: 0, dismissed = reminder?.dismissed ?: false))
        }
                }, Modifier.weight(1f).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text("Save") }
            }
        }
    }

    if (showDate) {
        MintDatePickerDialog(
            initialDate = dateTime.toLocalDate(),
            onDismiss = { showDate = false },
            onSelectDate = { date ->
                dateTime = date.atTime(dateTime.toLocalTime()).atZone(zone)
                timeError = false
                showDate = false
            }
        )
    }
    if (showTime) {
        ManualTimeDialog(initial = dateTime, onDismiss = { showTime = false }, onConfirm = { hour, minute -> dateTime = setManualTimeAtMinutePrecision(dateTime, hour, minute); timeError = false; showTime = false })
    }
    if (showDueDate) {
        MintDatePickerDialog(
            initialDate = (dueDateTime ?: dateTime).toLocalDate(),
            onDismiss = { showDueDate = false },
            onSelectDate = { date ->
                val base = dueDateTime ?: dateTime
                dueDateTime = date.atTime(base.toLocalTime()).atZone(zone)
                showDueDate = false
            }
        )
    }
    if (showDueTime) {
        val initialDueTime = dueDateTime ?: dateTime.withHour(18).withMinute(0)
        ManualTimeDialog(initial = initialDueTime, onDismiss = { showDueTime = false }, onConfirm = { hour, minute -> dueDateTime = setManualTimeAtMinutePrecision(initialDueTime, hour, minute); showDueTime = false })
    }
    if (showRepeatEndDate) {
        val initialEndDate = repeatUntil?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: dateTime.toLocalDate().plusMonths(1)
        MintDatePickerDialog(
            initialDate = initialEndDate,
            onDismiss = { showRepeatEndDate = false },
            onSelectDate = { selectedDate ->
                repeatUntil = selectedDate.plusDays(1).atStartOfDay(zone).minusNanos(1).toInstant().toEpochMilli()
                showRepeatEndDate = false
            }
        )
    }
}
