package com.offline.reminder.backup

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.offline.reminder.SettingsCard
import com.offline.reminder.SettingsToggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun BackupRestoreSettings(context: Context, onMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val preferences = remember { context.getSharedPreferences("backup_state", Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(BackupStateStore.backupEnabled(context)) }
    var folderUri by remember { mutableStateOf(BackupStateStore.folderUri(context)) }
    var frequency by remember { mutableStateOf(BackupStateStore.frequency(context)) }
    var hour by remember { mutableIntStateOf(BackupStateStore.scheduleHour(context)) }
    var minute by remember { mutableIntStateOf(BackupStateStore.scheduleMinute(context)) }
    var weeklyDay by remember { mutableIntStateOf(BackupStateStore.weeklyDay(context)) }
    var monthlyDate by remember { mutableStateOf(BackupStateStore.monthlyDate(context).toString()) }
    var status by remember { mutableStateOf(BackupStateStore.status(context)) }
    var lastSuccess by remember { mutableStateOf(BackupStateStore.lastSuccess(context)) }
    var lastError by remember { mutableStateOf(BackupStateStore.lastError(context)) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(status == "IN_PROGRESS") }

    fun refreshState() {
        enabled = BackupStateStore.backupEnabled(context)
        folderUri = BackupStateStore.folderUri(context)
        frequency = BackupStateStore.frequency(context)
        hour = BackupStateStore.scheduleHour(context)
        minute = BackupStateStore.scheduleMinute(context)
        weeklyDay = BackupStateStore.weeklyDay(context)
        monthlyDate = BackupStateStore.monthlyDate(context).toString()
        status = BackupStateStore.status(context)
        lastSuccess = BackupStateStore.lastSuccess(context)
        lastError = BackupStateStore.lastError(context)
        busy = status == "IN_PROGRESS"
    }

    DisposableEffect(preferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshState() }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val selected = result.data!!
            scope.launch {
                try {
                    val treeUri = withContext(Dispatchers.IO) {
                        val uri = LocalBackupStorage.persistSelectedFolder(context, selected)
                        LocalBackupStorage.getOrCreateBackupFolder(context, uri)
                        BackupStateStore.saveFolderUri(context, uri)
                        uri
                    }
                    folderUri = treeUri
                    onMessage("MyTick backup folder is ready in the selected local storage location.")
                    if (enabled && !hasBackupSecurity(context)) showSecurityDialog = true
                } catch (failure: Exception) {
                    onMessage(failure.message ?: "Could not use the selected backup folder.")
                }
            }
        }
    }

    fun chooseFolder() {
        folderPicker.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildTreeDocumentUri(
                        "com.android.externalstorage.documents",
                        "primary:Download"
                    )
                )
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            }
        )
    }

    fun chooseTime() {
        TimePickerDialog(
            context,
            { _, selectedHour, selectedMinute ->
                hour = selectedHour
                minute = selectedMinute
                BackupStateStore.setScheduleTime(context, selectedHour, selectedMinute)
            },
            hour,
            minute,
            DateFormat.is24HourFormat(context)
        ).show()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Backup & Restore", style = MaterialTheme.typography.titleMedium, maxLines = 1)
        SettingsCard("Local backup") {
            SettingsToggle("Backup", enabled) { turnOn ->
                enabled = turnOn
                BackupStateStore.setBackupEnabled(context, turnOn)
                if (turnOn) {
                    if (folderUri == null) chooseFolder()
                    else if (!hasBackupSecurity(context)) showSecurityDialog = true
                }
            }
            Text(
                if (enabled) "Choose where backups are saved and how often they run."
                else "Turn on backup to show folder and automatic backup settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (enabled) {
            SettingsCard("Backup folder") {
                Text(if (folderUri == null) "Choose a local storage location" else "MyTick folder is ready")
                OutlinedButton(
                    enabled = !busy,
                    onClick = ::chooseFolder,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (folderUri == null) "Choose folder" else "Change folder") }
                Text(
                    "MyTick creates its own folder inside the location you choose. Android requires this one-time permission so the backup stays outside the app after uninstall.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SettingsCard("Automatic backup") {
                Text("Back up reminders and saved settings:", style = MaterialTheme.typography.bodyMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "IMMEDIATELY" to "Immediately",
                        "DAILY" to "Daily",
                        "WEEKLY" to "Weekly",
                        "MONTHLY" to "Monthly"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = frequency == value,
                            onClick = {
                                BackupStateStore.setFrequency(context, value)
                                frequency = value
                            },
                            label = { Text(label) }
                        )
                    }
                }

                if (frequency != "IMMEDIATELY") {
                    OutlinedButton(onClick = ::chooseTime, modifier = Modifier.fillMaxWidth()) {
                        Text("Backup time: ${formatScheduleTime(context, hour, minute)}")
                    }
                }

                if (frequency == "WEEKLY") {
                    Text("Day of week", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        DayOfWeek.values().forEach { day ->
                            FilterChip(
                                selected = weeklyDay == day.value,
                                onClick = {
                                    weeklyDay = day.value
                                    BackupStateStore.setWeeklyDay(context, day.value)
                                },
                                label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault())) }
                            )
                        }
                    }
                }

                if (frequency == "MONTHLY") {
                    OutlinedTextField(
                        value = monthlyDate,
                        onValueChange = { value ->
                            monthlyDate = value.filter(Char::isDigit).take(2)
                            monthlyDate.toIntOrNull()?.takeIf { it in 1..31 }?.let {
                                BackupStateStore.setMonthlyDate(context, it)
                            }
                        },
                        label = { Text("Day of month (1–31)") },
                        supportingText = { Text("If a month is shorter, its last day is used.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    "Android can delay scheduled backups while the device is idle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SettingsCard("Backup status") {
                Text(
                    when (status) {
                        "SUCCESS" -> "Last backup completed"
                        "IN_PROGRESS" -> "Backup in progress"
                        "FAILED", "SETUP_REQUIRED" -> lastError ?: "Backup needs attention"
                        else -> "Never backed up"
                    }
                )
                if (lastSuccess > 0L) Text("Last successful: ${formatBackupTime(lastSuccess)}")
                if (status == "FAILED" || status == "SETUP_REQUIRED") {
                    lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Button(
                    enabled = !busy && BackupStateStore.backupReady(context),
                    onClick = {
                        busy = true
                        BackupStateStore.setStatus(context, "IN_PROGRESS")
                        BackupScheduler.enqueueManual(context)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                    else Text("Back Up Now")
                }
            }

            SettingsCard("Backup security") {
                val securityConfigured = hasBackupSecurity(context)
                OutlinedButton(
                    enabled = !busy,
                    onClick = { showSecurityDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (securityConfigured) "Update backup security" else "Set backup security") }
            }
        }
    }

    if (showSecurityDialog) {
        BackupSecurityDialog(
            context = context,
            setupMode = !hasBackupSecurity(context),
            onDismiss = { showSecurityDialog = false },
            onComplete = { message ->
                showSecurityDialog = false
                onMessage(message)
            }
        )
    }

}

@Composable
fun BackupInstallFlow(
    context: Context,
    onStartFresh: () -> Unit,
    onRestoreComplete: (RestoreResult) -> Unit
) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf<List<LocalBackupDocument>>(emptyList()) }
    var selectedFile by remember { mutableStateOf<LocalBackupDocument?>(null) }
    var preparedRestore by remember { mutableStateOf<PreparedRestore?>(null) }
    var restoreResult by remember { mutableStateOf<RestoreResult?>(null) }
    var showBackupList by remember { mutableStateOf(false) }
    var showPassphrase by remember { mutableStateOf(false) }
    var showRecoveryAnswers by remember { mutableStateOf(false) }
    var recoveryPrompts by remember { mutableStateOf<List<BackupRecoveryPrompt>>(emptyList()) }
    var needsNewPasskey by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val selected = result.data!!
            busy = true
            error = null
            scope.launch {
                try {
                    val (_, availableFiles) = withContext(Dispatchers.IO) {
                        val uri = LocalBackupStorage.persistSelectedFolder(context, selected)
                        BackupStateStore.saveFolderUri(context, uri)
                        uri to LocalBackupStorage.listBackups(context, uri)
                    }
                    files = availableFiles
                    if (files.isEmpty()) {
                        error = "No MyTick backup was found in that folder. Choose the folder containing the MyTick subfolder."
                    } else {
                        showBackupList = true
                    }
                } catch (failure: Exception) {
                    error = failure.message ?: "Could not read the selected backup folder."
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Welcome to MyTick", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            "Restore encrypted reminders from a local backup folder, or start a new installation.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(
            enabled = !busy,
            onClick = {
                folderPicker.launch(
                    Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        )
                    }
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Checking backup folder…" else "Restore from local backup") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            enabled = !busy,
            onClick = onStartFresh,
            modifier = Modifier.fillMaxWidth()
        ) { Text("New installation") }
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }

    if (showBackupList) {
        AlertDialog(
            onDismissRequest = { showBackupList = false },
            title = { Text("Choose a backup") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    files.forEach { file ->
                        OutlinedButton(
                            onClick = {
                                selectedFile = file
                                showBackupList = false
                                showPassphrase = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(formatBackupTime(file.lastModified))
                                Text(file.name, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBackupList = false }) { Text("Cancel") }
            }
        )
    }

    if (showPassphrase) {
        BackupPassphraseDialog(
            busy = busy,
            error = error,
            onDismiss = { showPassphrase = false; selectedFile = null },
            onForgotPassphrase = {
                val file = selectedFile
                if (file == null) {
                    error = "Choose a backup file first."
                } else {
                    showPassphrase = false
                    busy = true
                    scope.launch {
                        try {
                            recoveryPrompts = withContext(Dispatchers.IO) {
                                val envelope = LocalBackupStorage.read(context, file.uri)
                                BackupCrypto.recoveryQuestions(envelope.manifest)
                            }
                            showRecoveryAnswers = true
                        } catch (failure: Exception) {
                            error = failure.message ?: "Could not read the backup recovery questions."
                            showPassphrase = true
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            onSubmit = { passphrase ->
                error = null
                val file = selectedFile
                if (file == null) {
                    passphrase.fill('\u0000')
                    error = "Choose a backup file first."
                    showPassphrase = false
                } else {
                    showPassphrase = false
                    busy = true
                    scope.launch {
                        try {
                            preparedRestore = withContext(Dispatchers.IO) {
                                BackupRestoreRepository.prepareRestore(context, file.uri, passphrase)
                            }
                        } catch (failure: Exception) {
                            passphrase.fill('\u0000')
                            error = failure.message ?: "The backup could not be verified."
                            showPassphrase = true
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        )
    }

    if (showRecoveryAnswers) {
        RecoveryAnswersDialog(
            prompts = recoveryPrompts,
            busy = busy,
            error = error,
            onDismiss = { showRecoveryAnswers = false; showPassphrase = true },
            onStartFresh = {
                showRecoveryAnswers = false
                showPassphrase = false
                selectedFile = null
                onStartFresh()
            },
            onSubmit = { enteredAnswers ->
                error = null
                val file = selectedFile
                if (file == null) {
                    enteredAnswers.values.forEach { it.fill('\u0000') }
                    error = "Choose a backup file first."
                    showRecoveryAnswers = false
                } else {
                    showRecoveryAnswers = false
                    busy = true
                    scope.launch {
                        try {
                            preparedRestore = withContext(Dispatchers.IO) {
                                BackupRestoreRepository.prepareRestoreWithAnswers(
                                    context,
                                    file.uri,
                                    enteredAnswers
                                )
                            }
                            needsNewPasskey = true
                            error = null
                        } catch (failure: Exception) {
                            enteredAnswers.values.forEach { it.fill('\u0000') }
                            error = failure.message ?: "The recovery answers did not verify this backup."
                            showRecoveryAnswers = true
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        )
    }

    if (needsNewPasskey) {
        val prepared = preparedRestore
        if (prepared != null) {
            SetRestoredPasskeyDialog(
                busy = busy,
                error = error,
                onDismiss = {
                    prepared.masterKey.fill(0)
                    preparedRestore = null
                    needsNewPasskey = false
                },
                onSubmit = { newPasskey ->
                    busy = true
                    scope.launch {
                        try {
                            val updatedManifest = withContext(Dispatchers.IO) {
                                BackupCrypto.rewrapPassphrase(prepared.manifest, prepared.masterKey, newPasskey)
                            }
                            preparedRestore = prepared.copy(manifest = updatedManifest)
                            needsNewPasskey = false
                        } catch (failure: Exception) {
                            error = failure.message ?: "Could not set the new passkey."
                        } finally {
                            newPasskey.fill('\u0000')
                            busy = false
                        }
                    }
                }
            )
        }
    }

    if (!needsNewPasskey) preparedRestore?.let { prepared ->
        AlertDialog(
            onDismissRequest = {
                prepared.masterKey.fill(0)
                preparedRestore = null
            },
            title = { Text("Backup verified") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Created: ${formatBackupTime(prepared.archive.createdAt)}")
                    Text("Reminders: ${prepared.archive.reminderCount}")
                    Text("Integrity: Verified")
                    Text("Restoring replaces reminders currently on this device.")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                restoreResult = withContext(Dispatchers.IO) {
                                    BackupRestoreRepository.applyRestore(context, prepared)
                                }
                                prepared.masterKey.fill(0)
                                preparedRestore = null
                            } catch (failure: Exception) {
                                prepared.masterKey.fill(0)
                                preparedRestore = null
                                error = failure.message ?: "The reminders could not be restored."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(if (busy) "Restoring…" else "Restore reminders") }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        prepared.masterKey.fill(0)
                        preparedRestore = null
                    }
                ) { Text("Cancel") }
            }
        )
    }

    restoreResult?.let { result ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Restore complete") },
            text = {
                Text(
                    if (result.remindersNotScheduled == 0) {
                        "${result.restoredReminders} reminders were restored."
                    } else {
                        "${result.restoredReminders} reminders were restored. " +
                            "${result.remindersNotScheduled} future reminders need exact-alarm access."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { onRestoreComplete(result) }) { Text("Continue to MyTick") }
            }
        )
    }
}

private data class RecoveryQuestionDraft(
    val prompt: String = "",
    val answer: String = "",
    val confirmation: String = ""
)

@Composable
private fun BackupSecurityDialog(
    context: Context,
    setupMode: Boolean,
    onDismiss: () -> Unit,
    onComplete: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var passkeyReady by remember { mutableStateOf(!setupMode) }
    var passkey by remember { mutableStateOf("") }
    var passkeyConfirmation by remember { mutableStateOf("") }
    var currentPasskey by remember { mutableStateOf("") }
    var useRecoveryAnswers by remember { mutableStateOf(false) }
    var passkeyCredentialVerified by remember { mutableStateOf(false) }
    var currentPrompts by remember { mutableStateOf<List<BackupRecoveryPrompt>>(emptyList()) }
    var recoveryAnswers by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var currentAnswers by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var currentAnswersVerified by remember { mutableStateOf(setupMode) }
    var drafts by remember { mutableStateOf(List(3) { RecoveryQuestionDraft() }) }
    var includeThird by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(setupMode) {
        if (!setupMode) {
            busy = true
            try {
                currentPrompts = withContext(Dispatchers.IO) {
                    val manifest = BackupStateStore.keyManifest(context)
                        ?: throw IllegalStateException("Backup key details are missing.")
                    BackupCrypto.recoveryQuestions(manifest)
                }
                drafts = List(3) { index ->
                    RecoveryQuestionDraft(prompt = currentPrompts.getOrNull(index)?.prompt.orEmpty())
                }
                includeThird = currentPrompts.size == 3
            } catch (failure: Exception) {
                error = failure.message ?: "Could not load recovery questions."
            } finally {
                busy = false
            }
        }
    }

    fun updateDraft(index: Int, update: (RecoveryQuestionDraft) -> RecoveryQuestionDraft) {
        drafts = drafts.mapIndexed { itemIndex, draft ->
            if (itemIndex == index) update(draft) else draft
        }
        error = null
    }

    fun collectQuestions(): List<BackupRecoveryQuestion> =
        drafts.take(if (includeThird) 3 else 2).map {
            BackupRecoveryQuestion(it.prompt.trim(), it.answer.toCharArray())
        }

    fun validateQuestionDrafts(): String? {
        val selected = drafts.take(if (includeThird) 3 else 2)
        if (selected.any { it.prompt.isBlank() }) return "Enter each recovery question."
        if (selected.any { it.answer.length !in 8..128 }) return "Each answer must be 8 to 128 characters."
        if (selected.any { it.answer != it.confirmation }) return "The recovery answers do not match their confirmations."
        return null
    }

    fun showUpdatedBackupMessage(action: String) {
        if (BackupStateStore.folderUri(context) != null) {
            onComplete("$action MyTick has queued a backup with the updated security settings.")
        } else {
            onComplete("$action Choose a backup folder and run Back Up Now to update the saved backup.")
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (setupMode) "Set backup security" else "Update backup security") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    listOf("Passkey", "Questions").forEachIndexed { index, label ->
                        Tab(
                            selected = selectedTab == index,
                            enabled = !busy && (!setupMode || index == 0 || passkeyReady),
                            onClick = { selectedTab = index },
                            text = { Text(label) }
                        )
                    }
                }

                if (selectedTab == 0 && setupMode) {
                    Text("Set the passkey first. It must be 6–18 characters.")
                    PasswordField("New passkey", passkey) {
                        passkey = it.take(18)
                        passkeyReady = false
                        error = null
                    }
                    PasswordField("Confirm passkey", passkeyConfirmation) {
                        passkeyConfirmation = it.take(18)
                        passkeyReady = false
                        error = null
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            when {
                                passkey.length !in 6..18 -> error = "Use a passkey from 6 to 18 characters."
                                passkey != passkeyConfirmation -> error = "The passkeys do not match."
                                else -> {
                                    passkeyReady = true
                                    selectedTab = 1
                                    error = null
                                }
                            }
                        }
                    ) { Text("Continue to questions") }
                } else if (selectedTab == 0) {
                    Text("Verify your current passkey, or choose recovery answers if you forgot it. New passkey fields appear after verification.")
                    if (!passkeyCredentialVerified) {
                        if (useRecoveryAnswers) {
                            currentPrompts.forEach { prompt ->
                                PasswordField(
                                    prompt.prompt,
                                    recoveryAnswers[prompt.index].orEmpty()
                                ) { value ->
                                    recoveryAnswers = recoveryAnswers + (prompt.index to value.take(128))
                                    passkeyCredentialVerified = false
                                    error = null
                                }
                            }
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    useRecoveryAnswers = false
                                    recoveryAnswers = emptyMap()
                                    passkeyCredentialVerified = false
                                    error = null
                                }
                            ) { Text("Use current passkey instead") }
                        } else {
                            PasswordField("Current passkey", currentPasskey) {
                                currentPasskey = it.take(18)
                                passkeyCredentialVerified = false
                                error = null
                            }
                            TextButton(
                                enabled = !busy && currentPrompts.isNotEmpty(),
                                onClick = {
                                    useRecoveryAnswers = true
                                    passkeyCredentialVerified = false
                                    error = null
                                }
                            ) { Text("Forgot passkey? Use recovery answers") }
                        }
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                val current = currentPasskey.toCharArray()
                                val answerChars = recoveryAnswers.filterValues { it.isNotBlank() }
                                    .mapValues { it.value.toCharArray() }
                                if (useRecoveryAnswers && answerChars.size < 2) {
                                    current.fill('\u0000')
                                    answerChars.values.forEach { it.fill('\u0000') }
                                    error = "Enter at least two recovery answers."
                                } else if (!useRecoveryAnswers && currentPasskey.isEmpty()) {
                                    current.fill('\u0000')
                                    error = "Enter your current passkey."
                                } else {
                                    busy = true
                                    scope.launch {
                                        var masterKey: ByteArray? = null
                                        try {
                                            withContext(Dispatchers.IO) {
                                                val manifest = BackupStateStore.keyManifest(context)
                                                    ?: throw IllegalStateException("Backup key details are missing.")
                                                val unlocked = if (useRecoveryAnswers) {
                                                    BackupCrypto.unlockWithRecoveryAnswers(manifest, answerChars)
                                                } else {
                                                    BackupCrypto.unlockWithPassphrase(manifest, current)
                                                }
                                                masterKey = unlocked
                                                requireLocalMasterKeyMatches(context, unlocked)
                                            }
                                            passkeyCredentialVerified = true
                                            error = null
                                        } catch (failure: Exception) {
                                            error = failure.message ?: "Could not verify the current credential."
                                        } finally {
                                            current.fill('\u0000')
                                            answerChars.values.forEach { it.fill('\u0000') }
                                            masterKey?.fill(0)
                                            busy = false
                                        }
                                    }
                                }
                            }
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                            else Text("Verify current credential")
                        }
                    } else {
                        Text(if (useRecoveryAnswers) "Recovery answers verified." else "Current passkey verified.")
                        PasswordField("New passkey (6–18 characters)", passkey) {
                            passkey = it.take(18)
                            error = null
                        }
                        PasswordField("Confirm new passkey", passkeyConfirmation) {
                            passkeyConfirmation = it.take(18)
                            error = null
                        }
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                when {
                                    passkey.length !in 6..18 -> error = "Use a passkey from 6 to 18 characters."
                                    passkey != passkeyConfirmation -> error = "The new passkeys do not match."
                                    else -> {
                                        val current = currentPasskey.toCharArray()
                                        val answerChars = recoveryAnswers.filterValues { it.isNotBlank() }
                                            .mapValues { it.value.toCharArray() }
                                        val newPasskey = passkey.toCharArray()
                                        busy = true
                                        scope.launch {
                                            var masterKey: ByteArray? = null
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    val manifest = BackupStateStore.keyManifest(context)
                                                        ?: throw IllegalStateException("Backup key details are missing.")
                                                    val unlocked = if (useRecoveryAnswers) {
                                                        BackupCrypto.unlockWithRecoveryAnswers(manifest, answerChars)
                                                    } else {
                                                        BackupCrypto.unlockWithPassphrase(manifest, current)
                                                    }
                                                    masterKey = unlocked
                                                    requireLocalMasterKeyMatches(context, unlocked)
                                                    val updated = BackupCrypto.rewrapPassphrase(
                                                        manifest,
                                                        unlocked,
                                                        newPasskey
                                                    )
                                                    saveManifestChange(context, manifest, updated)
                                                }
                                                showUpdatedBackupMessage("Passkey updated.")
                                            } catch (failure: Exception) {
                                                error = failure.message ?: "Could not update the passkey."
                                            } finally {
                                                current.fill('\u0000')
                                                answerChars.values.forEach { it.fill('\u0000') }
                                                newPasskey.fill('\u0000')
                                                masterKey?.fill(0)
                                                busy = false
                                            }
                                        }
                                    }
                                }
                            }
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                            else Text("Save passkey")
                        }
                    }
                } else if (setupMode) {
                    Text("Set two questions and answers. A third is optional; recovery accepts any two correct answers.")
                    drafts.take(if (includeThird) 3 else 2).forEachIndexed { index, draft ->
                        RecoveryQuestionFields(
                            number = index + 1,
                            prompt = draft.prompt,
                            answer = draft.answer,
                            confirmation = draft.confirmation,
                            onPromptChange = { value -> updateDraft(index) { it.copy(prompt = value) } },
                            onAnswerChange = { value -> updateDraft(index) { it.copy(answer = value.take(128)) } },
                            onConfirmationChange = { value ->
                                updateDraft(index) { it.copy(confirmation = value.take(128)) }
                            }
                        )
                    }
                    FilterChip(
                        selected = includeThird,
                        onClick = { includeThird = !includeThird; error = null },
                        label = { Text(if (includeThird) "Remove third question" else "Add a third question") }
                    )
                    Text(
                        "Answers must be at least 8 characters. Use private questions and answers that are difficult to guess.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            error = validateQuestionDrafts()
                            if (error == null) {
                                val questionSet = collectQuestions()
                                val newPasskey = passkey.toCharArray()
                                busy = true
                                scope.launch {
                                    var created: CreatedBackupKey? = null
                                    try {
                                        val createdKey = withContext(Dispatchers.IO) {
                                            BackupCrypto.createKey(newPasskey, questionSet)
                                        }
                                        created = createdKey
                                        withContext(Dispatchers.IO) {
                                            persistCreatedSecurity(context, createdKey)
                                        }
                                        onComplete("Backup passkey and recovery questions are saved.")
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "Could not save backup security."
                                    } finally {
                                        created?.masterKey?.fill(0)
                                        questionSet.forEach { it.answer.fill('\u0000') }
                                        newPasskey.fill('\u0000')
                                        busy = false
                                    }
                                }
                            }
                        }
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                        else Text("Save passkey and questions")
                    }
                } else if (!currentAnswersVerified) {
                    Text("Enter the current answers. Fill in all displayed questions; at least two must be correct.")
                    currentPrompts.forEach { prompt ->
                        PasswordField(prompt.prompt, currentAnswers[prompt.index].orEmpty()) { value ->
                            currentAnswers = currentAnswers + (prompt.index to value.take(128))
                            error = null
                        }
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            val entered = currentAnswers.filterValues { it.isNotBlank() }
                            if (entered.size < 2) {
                                error = "Enter at least two current answers."
                            } else {
                                val answerChars = entered.mapValues { it.value.toCharArray() }
                                busy = true
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            val manifest = BackupStateStore.keyManifest(context)
                                                ?: throw IllegalStateException("Backup key details are missing.")
                                            val recovered = BackupCrypto.unlockWithRecoveryAnswers(manifest, answerChars)
                                            val local = BackupCrypto.loadLocalMasterKey(context)
                                                ?: throw IllegalStateException("The local backup key is missing.")
                                            try {
                                                check(java.security.MessageDigest.isEqual(recovered, local)) {
                                                    "The recovery answers do not match this device's backup setup."
                                                }
                                            } finally {
                                                recovered.fill(0)
                                                local.fill(0)
                                            }
                                        }
                                        currentAnswersVerified = true
                                        error = null
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "The current answers could not be verified."
                                    } finally {
                                        answerChars.values.forEach { it.fill('\u0000') }
                                        busy = false
                                    }
                                }
                            }
                        }
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                        else Text("Verify current answers")
                    }
                } else {
                    Text("Enter the replacement questions and answers.")
                    drafts.take(if (includeThird) 3 else 2).forEachIndexed { index, draft ->
                        RecoveryQuestionFields(
                            number = index + 1,
                            prompt = draft.prompt,
                            answer = draft.answer,
                            confirmation = draft.confirmation,
                            onPromptChange = { value -> updateDraft(index) { it.copy(prompt = value) } },
                            onAnswerChange = { value -> updateDraft(index) { it.copy(answer = value.take(128)) } },
                            onConfirmationChange = { value ->
                                updateDraft(index) { it.copy(confirmation = value.take(128)) }
                            }
                        )
                    }
                    FilterChip(
                        selected = includeThird,
                        onClick = { includeThird = !includeThird; error = null },
                        label = { Text(if (includeThird) "Remove third question" else "Add a third question") }
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            error = validateQuestionDrafts()
                            if (error == null) {
                                val questionSet = collectQuestions()
                                busy = true
                                scope.launch {
                                    var masterKey: ByteArray? = null
                                    try {
                                        withContext(Dispatchers.IO) {
                                            val manifest = BackupStateStore.keyManifest(context)
                                                ?: throw IllegalStateException("Backup key details are missing.")
                                            val unlocked = BackupCrypto.loadLocalMasterKey(context)
                                                ?: throw IllegalStateException("The local backup key is missing.")
                                            masterKey = unlocked
                                            val updated = BackupCrypto.rewrapRecoveryQuestions(
                                                manifest,
                                                unlocked,
                                                questionSet
                                            )
                                            saveManifestChange(context, manifest, updated)
                                        }
                                        showUpdatedBackupMessage("Recovery questions and answers updated.")
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "Could not update the recovery questions."
                                    } finally {
                                        masterKey?.fill(0)
                                        questionSet.forEach { it.answer.fill('\u0000') }
                                        busy = false
                                    }
                                }
                            }
                        }
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                        else Text("Save new questions and answers")
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RecoveryQuestionFields(
    number: Int,
    prompt: String,
    answer: String,
    confirmation: String,
    onPromptChange: (String) -> Unit,
    onAnswerChange: (String) -> Unit,
    onConfirmationChange: (String) -> Unit
) {
    Text("Recovery question $number", style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(
        value = prompt,
        onValueChange = onPromptChange,
        label = { Text("Your question") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    PasswordField("Answer (8–128 characters)", answer, onAnswerChange)
    PasswordField("Confirm answer", confirmation, onConfirmationChange)
}

private fun persistCreatedSecurity(context: Context, created: CreatedBackupKey) {
    val previousMasterKey = BackupCrypto.loadLocalMasterKey(context)
    val previousManifest = BackupStateStore.keyManifest(context)
    try {
        BackupCrypto.saveLocalKey(context, created.masterKey)
        BackupStateStore.saveManifest(context, created.manifest)
    } catch (failure: Exception) {
        try {
            if (previousMasterKey == null) BackupCrypto.removeLocalMasterKey(context)
            else BackupCrypto.saveLocalMasterKey(context, previousMasterKey)
        } catch (rollbackFailure: Exception) {
            failure.addSuppressed(rollbackFailure)
        }
        try {
            BackupStateStore.restoreManifest(context, previousManifest)
        } catch (rollbackFailure: Exception) {
            failure.addSuppressed(rollbackFailure)
        }
        throw failure
    } finally {
        previousMasterKey?.fill(0)
    }
}

private fun saveManifestChange(
    context: Context,
    previousManifest: BackupKeyManifest,
    updatedManifest: BackupKeyManifest
) {
    try {
        BackupStateStore.saveManifest(context, updatedManifest)
    } catch (failure: Exception) {
        try {
            BackupStateStore.restoreManifest(context, previousManifest)
        } catch (rollbackFailure: Exception) {
            failure.addSuppressed(rollbackFailure)
        }
        throw failure
    }
}

private fun hasBackupSecurity(context: Context): Boolean =
    BackupCrypto.hasLocalMasterKey(context) &&
        BackupStateStore.keyManifest(context)?.let(BackupCrypto::hasRecoveryQuestions) == true

private fun requireLocalMasterKeyMatches(context: Context, candidate: ByteArray) {
    val local = BackupCrypto.loadLocalMasterKey(context)
        ?: throw IllegalStateException("The local backup key is missing.")
    try {
        check(java.security.MessageDigest.isEqual(candidate, local)) {
            "The credential does not match this device's backup setup."
        }
    } finally {
        local.fill(0)
    }
}

@Composable
private fun BackupPassphraseDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onForgotPassphrase: () -> Unit,
    onSubmit: (CharArray) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter backup passkey") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Passkey") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(enabled = !busy, onClick = onForgotPassphrase) {
                    Text("Forgot passkey? Recover with answers")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && passphrase.isNotEmpty(),
                onClick = { onSubmit(passphrase.toCharArray()); passphrase = "" }
            ) {
                if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                else Text("Verify backup")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RecoveryAnswersDialog(
    prompts: List<BackupRecoveryPrompt>,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onStartFresh: () -> Unit,
    onSubmit: (Map<Int, CharArray>) -> Unit
) {
    var answers by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var validationError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Recover with security answers") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Enter any two correct answers. You can retry if they do not match.")
                prompts.forEach { prompt ->
                    PasswordField(
                        prompt.prompt,
                        answers[prompt.index].orEmpty()
                    ) { value ->
                        answers = answers + (prompt.index to value.take(128))
                        validationError = null
                    }
                }
                validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    val entered = answers.filterValues { it.isNotBlank() }
                    if (entered.size < 2) {
                        validationError = "Enter at least two recovery answers."
                    } else {
                        onSubmit(entered.mapValues { it.value.toCharArray() })
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                else Text("Verify answers")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = !busy, onClick = onDismiss) { Text("Back") }
                TextButton(enabled = !busy, onClick = onStartFresh) { Text("Start fresh") }
            }
        }
    )
}

@Composable
private fun SetRestoredPasskeyDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> Unit
) {
    var passkey by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Set a new passkey") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recovery succeeded. Choose a new passkey for future backups.")
                PasswordField("New passkey (6–18 characters)", passkey) {
                    passkey = it.take(18)
                    validationError = null
                }
                PasswordField("Confirm new passkey", confirmation) {
                    confirmation = it.take(18)
                    validationError = null
                }
                validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        passkey.length !in 6..18 -> validationError = "Use 6 to 18 characters."
                        passkey != confirmation -> validationError = "The passkeys do not match."
                        else -> onSubmit(passkey.toCharArray())
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                else Text("Save passkey and continue")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel restore") }
        }
    )
}

private fun formatBackupTime(timestamp: Long): String {
    if (timestamp <= 0L) return "Date unavailable"
    return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(timestamp))
}

private fun formatScheduleTime(context: Context, hour: Int, minute: Int): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
        .format(LocalTime.of(hour, minute))
}

@Composable
private fun PasswordField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}
