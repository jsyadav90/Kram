package com.offline.reminder.backup

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.offline.reminder.AppPreferencesState
import com.offline.reminder.SettingsCard
import com.offline.reminder.SettingsToggle
import com.offline.reminder.data.ReminderDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface BackupAction {
    data object Connect : BackupAction
    data object UploadManifest : BackupAction
    data object ManualBackup : BackupAction
    data object ListRestoreFiles : BackupAction
    data class PrepareRestore(val file: DriveBackupFile, val passphrase: CharArray) : BackupAction
    data class ApplyRestore(
        val prepared: PreparedRestore,
        val recoveryCode: String,
        val firstQuestionId: String,
        val firstAnswer: CharArray,
        val secondQuestionId: String,
        val secondAnswer: CharArray
    ) : BackupAction
}

@Composable
fun BackupRestoreSettings(context: Context, onMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val settingsPreferences = remember {
        context.getSharedPreferences("backup_state", Context.MODE_PRIVATE)
    }
    var accountEmail by remember { mutableStateOf(BackupStateStore.accountEmail(context)) }
    var autoBackup by remember { mutableStateOf(BackupStateStore.automaticEnabled(context)) }
    var frequency by remember { mutableStateOf(BackupStateStore.frequency(context)) }
    var networkPolicy by remember { mutableStateOf(BackupStateStore.networkPolicy(context)) }
    var passphraseReminderEnabled by remember { mutableStateOf(BackupStateStore.passphraseReminderEnabled(context)) }
    var status by remember { mutableStateOf(BackupStateStore.status(context)) }
    var lastAttempt by remember { mutableStateOf(BackupStateStore.lastAttempt(context)) }
    var lastSuccess by remember { mutableStateOf(BackupStateStore.lastSuccess(context)) }
    var lastSize by remember { mutableStateOf(BackupStateStore.lastSize(context)) }
    var lastError by remember { mutableStateOf(BackupStateStore.lastError(context)) }
    var action by remember { mutableStateOf<BackupAction?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showSetup by remember { mutableStateOf(false) }
    var showDisconnectConfirmation by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var restoreFiles by remember { mutableStateOf<List<DriveBackupFile>>(emptyList()) }
    var preparedRestore by remember { mutableStateOf<PreparedRestore?>(null) }
    var showRestorePreview by remember { mutableStateOf(false) }
    var pendingRecoveryCode by remember { mutableStateOf<String?>(null) }
    var restoreFile by remember { mutableStateOf<DriveBackupFile?>(null) }
    var showPassphrasePrompt by remember { mutableStateOf(false) }
    var confirmAccountChange by remember { mutableStateOf(false) }
    var askAutomaticBackup by remember { mutableStateOf(false) }
    var showRecoveryWizard by remember { mutableStateOf(false) }
    var showMobileDataConfirmation by remember { mutableStateOf(false) }
    var selectedForMobileOverride by remember { mutableStateOf(false) }
    var showLocalRecoveryQuestions by remember { mutableStateOf(false) }
    var localRecoveryQuestions by remember { mutableStateOf<List<BackupSecurityQuestion>>(emptyList()) }
    var localMasterKey by remember { mutableStateOf<ByteArray?>(null) }
    var localKeyManifest by remember { mutableStateOf<BackupKeyManifest?>(null) }
    var showNewPassphrase by remember { mutableStateOf(false) }

    fun refreshState() {
        accountEmail = BackupStateStore.accountEmail(context)
        autoBackup = BackupStateStore.automaticEnabled(context)
        frequency = BackupStateStore.frequency(context)
        networkPolicy = BackupStateStore.networkPolicy(context)
        passphraseReminderEnabled = BackupStateStore.passphraseReminderEnabled(context)
        status = BackupStateStore.status(context)
        lastAttempt = BackupStateStore.lastAttempt(context)
        lastSuccess = BackupStateStore.lastSuccess(context)
        lastSize = BackupStateStore.lastSize(context)
        lastError = BackupStateStore.lastError(context)
    }

    DisposableEffect(settingsPreferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshState() }
        settingsPreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settingsPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                val questions = withContext(Dispatchers.IO) {
                    runCatching { BackupSecurityQuestions.getQuestions(context) }
                }
                questions.fold(
                    onSuccess = { localRecoveryQuestions = it; showLocalRecoveryQuestions = true },
                    onFailure = { failure -> onMessage(failure.message ?: "Local recovery questions could not be loaded.") }
                )
            }
        } else {
            onMessage("Device authentication was cancelled. The backup passphrase was not changed.")
        }
    }

    suspend fun handleAuthorizedAction(token: String, requestedAction: BackupAction?) {
        val client = GoogleDriveBackupClient(token)
        val email = client.getAccountEmail()
        val selected = BackupStateStore.accountEmail(context)
        if (selected != null && !selected.equals(email, ignoreCase = true)) {
            throw IllegalStateException("Google authorized $email, but Kram is connected to $selected. Change the backup account first.")
        }
        when (requestedAction) {
            BackupAction.Connect -> {
                BackupStateStore.saveAccount(context, email)
                onMessage("Connected Google account: $email")
            }
            BackupAction.UploadManifest -> {
                val manifest = BackupStateStore.keyManifest(context)
                    ?: throw IllegalStateException("Set up an encrypted backup passphrase first.")
                val vaultAccount = BackupStateStore.vaultAccountEmail(context)
                val pendingAccount = BackupStateStore.pendingVaultAccountEmail(context)
                require(vaultAccount == null || vaultAccount.equals(email, ignoreCase = true) ||
                    pendingAccount.equals(email, ignoreCase = true)) {
                    "This backup vault belongs to another Google account. Set up a new vault for this account."
                }
                BackupStateStore.saveAccount(context, email)
                val prefix = "kram-key-${manifest.keyId}-"
                val files = client.listAppDataFiles()
                val latestVersion = files.filter { it.name.startsWith(prefix) }
                    .maxOfOrNull { it.name.removePrefix(prefix).removeSuffix(".json").toLongOrNull() ?: 0L } ?: 0L
                if (latestVersion < manifest.updatedAt) {
                    client.upload(
                        "$prefix${manifest.updatedAt}.json",
                        "application/json",
                        BackupCrypto.encodeManifest(manifest).toByteArray(Charsets.UTF_8)
                    )
                }
                BackupStateStore.markManifestUploaded(context, email)
                BackupScheduler.refresh(context)
                onMessage("Encrypted backup key is safely stored in this Google account.")
            }
            BackupAction.ManualBackup -> {
                if (selected == null) BackupStateStore.saveAccount(context, email)
                require(BackupStateStore.manifestUploaded(context)) {
                    "Finish encrypted backup setup before creating a backup."
                }
                require(
                    BackupStateStore.vaultAccountEmail(context).equals(email, ignoreCase = true)
                ) {
                    "This encrypted backup vault belongs to another Google account."
                }
                BackupScheduler.enqueueManual(context, selectedForMobileOverride)
                status = "IN_PROGRESS"
                onMessage("Backup queued. Kram will report success only after Google Drive confirms the upload.")
            }
            BackupAction.ListRestoreFiles -> {
                if (selected == null) BackupStateStore.saveAccount(context, email)
                val files = client.listAppDataFiles()
                    .filter { it.name.startsWith("kram-backup-") && it.name.endsWith(".json") }
                    .sortedByDescending { it.modifiedTime.orEmpty() }
                restoreFiles = files
                showHistory = true
                if (files.isEmpty()) onMessage("No Backup Found in this Google account.")
            }
            is BackupAction.PrepareRestore -> {
                if (selected == null) BackupStateStore.saveAccount(context, email)
                val prepared = BackupRestoreRepository.prepareRestore(
                    client,
                    requestedAction.file.id,
                    requestedAction.passphrase
                )
                preparedRestore = prepared
                pendingRecoveryCode = BackupCrypto.generateRecoveryCode()
                restoreFile = requestedAction.file
                showPassphrasePrompt = false
                showRestorePreview = true
            }
            is BackupAction.ApplyRestore -> {
                val result = BackupRestoreRepository.applyRestore(
                    context = context,
                    client = client,
                    prepared = requestedAction.prepared,
                    newRecoveryCode = requestedAction.recoveryCode,
                    questionOneId = requestedAction.firstQuestionId,
                    answerOne = requestedAction.firstAnswer,
                    questionTwoId = requestedAction.secondQuestionId,
                    answerTwo = requestedAction.secondAnswer
                )
                requestedAction.prepared.masterKey.fill(0)
                preparedRestore = null
                showRestorePreview = false
                pendingRecoveryCode = null
                refreshState()
                AppPreferencesState.darkMode.value =
                    context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).getBoolean("dark", false)
                AppPreferencesState.use24Hour.value =
                    context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).getBoolean("24h", false)
                AppPreferencesState.fontScale.floatValue =
                    context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).getFloat("font_scale", 1f)
                AppPreferencesState.datePattern.value =
                    context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
                        .getString("date_pattern", "MMM d, yyyy") ?: "MMM d, yyyy"
                onMessage(
                    if (result.remindersNotScheduled == 0) {
                        "Backup restored successfully. ${result.restoredReminders} reminders were restored."
                    } else {
                        "Backup data was restored, but ${result.remindersNotScheduled} future reminders could not be scheduled. Check exact-alarm access."
                    }
                )
                askAutomaticBackup = !settingsPreferences.getBoolean("post_restore_backup_prompted", false)
                settingsPreferences.edit().putBoolean("post_restore_backup_prompted", true).apply()
            }
            null -> throw IllegalStateException("No backup operation was selected.")
        }
    }

    fun runAuthorizedAction(token: String, requestedAction: BackupAction?) {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { handleAuthorizedAction(token, requestedAction) }
            } catch (failure: Exception) {
                onMessage(failure.message ?: "Backup operation failed.")
            } finally {
                busy = false
                refreshState()
            }
        }
    }

    val authorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val requestedAction = action
        if (result.resultCode != Activity.RESULT_OK) {
            discardAction(requestedAction)
            action = null
            busy = false
            onMessage("Google account authorization was cancelled.")
        } else {
            GoogleDriveAuthorization.completeAuthorization(
                context,
                result.data,
                onToken = { token ->
                    action = null
                    scope.launch { runAuthorizedAction(token, requestedAction) }
                },
                onError = { message ->
                    discardAction(requestedAction)
                    action = null
                    busy = false
                    onMessage(message)
                }
            )
        }
    }

    fun requestAuthorization(requestedAction: BackupAction) {
        val activity = context.findActivity()
        if (activity == null) {
            discardAction(requestedAction)
            onMessage("Google authorization is unavailable from this screen.")
            return
        }
        action = requestedAction
        busy = true
        GoogleDriveAuthorization.authorize(
            activity,
            authorizationLauncher,
            onToken = { token ->
                action = null
                runAuthorizedAction(token, requestedAction)
            },
            onError = { message ->
                discardAction(requestedAction)
                action = null
                busy = false
                onMessage(message)
            }
        )
    }

    val manifest = runCatching { BackupStateStore.keyManifest(context) }.getOrNull()
    val keyAccountMatches = BackupStateStore.vaultAccountEmail(context)
        .equals(accountEmail, ignoreCase = true)
    val configuredForAccount = manifest != null && BackupStateStore.manifestUploaded(context) && keyAccountMatches

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Backup & Restore", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Text(
            "Automatic Backup is off until you turn it on. Backups are compressed and encrypted on this device before upload.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        SettingsCard("Google account") {
            Text(accountEmail ?: "No Google account connected")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        if (accountEmail == null) requestAuthorization(BackupAction.Connect)
                        else confirmAccountChange = true
                    }
                ) { Text(if (accountEmail == null) "Connect Account" else "Change Account") }
                if (accountEmail != null) {
                    TextButton(enabled = !busy, onClick = { showDisconnectConfirmation = true }) { Text("Disconnect") }
                }
            }
            Text(
                "Only the app-specific Drive folder is used. Kram does not request Gmail access.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard("Automatic backup") {
            SettingsToggle("Automatic Backup", autoBackup) { enabled ->
                if (enabled && !configuredForAccount) {
                    onMessage("Connect an account and finish encrypted backup setup before enabling automatic backups.")
                } else {
                    try {
                        BackupStateStore.setAutomaticEnabled(context, enabled)
                        autoBackup = enabled
                    } catch (failure: Exception) {
                        onMessage(failure.message ?: "Could not update automatic backup.")
                    }
                }
            }
            if (autoBackup) {
                Text("Backup frequency", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("ON_CHANGE" to "On change", "DAILY" to "Daily", "WEEKLY" to "Weekly", "MONTHLY" to "Monthly")
                        .forEach { (value, label) ->
                            FilterChip(
                                selected = frequency == value,
                                onClick = { BackupStateStore.setFrequency(context, value); frequency = value },
                                label = { Text(label) }
                            )
                        }
                }
                Text("Network policy", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = networkPolicy == "ANY",
                        onClick = { BackupStateStore.setNetworkPolicy(context, "ANY"); networkPolicy = "ANY" },
                        label = { Text("Any network") }
                    )
                    FilterChip(
                        selected = networkPolicy == "WIFI_ONLY",
                        onClick = { BackupStateStore.setNetworkPolicy(context, "WIFI_ONLY"); networkPolicy = "WIFI_ONLY" },
                        label = { Text("Wi-Fi only") }
                    )
                }
                if (networkPolicy == "ANY") {
                    Text(
                        "Using mobile data for backup may consume your internet data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (manifest == null || !keyAccountMatches) {
                OutlinedButton(
                    enabled = !busy && accountEmail != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showSetup = true }
                ) {
                    Text(if (manifest == null) "Set up encrypted backups" else "Set up a new vault for this account")
                }
            } else if (!BackupStateStore.manifestUploaded(context)) {
                Button(
                    enabled = !busy && accountEmail != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { requestAuthorization(BackupAction.UploadManifest) }
                ) { Text("Finish encrypted backup setup") }
            }
            if (manifest != null && accountEmail != null && BackupCrypto.hasLocalMasterKey(context) &&
                BackupSecurityQuestions.hasQuestions(context)
            ) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        val keyguard = context.getSystemService(KeyguardManager::class.java)
                        if (keyguard == null || !keyguard.isDeviceSecure) {
                            onMessage("Set a secure Android screen lock before resetting the backup passphrase.")
                        } else {
                            val intent = keyguard.createConfirmDeviceCredentialIntent(
                                "Confirm device identity",
                                "Verify your Android screen lock to reset the backup passphrase."
                            )
                            if (intent == null) onMessage("Device credential verification is unavailable.")
                            else deviceCredentialLauncher.launch(intent)
                        }
                    }
                ) { Text("Forgot backup passphrase?") }
            }
        }

        if (BackupCrypto.hasLocalMasterKey(context)) {
            SettingsCard("Passphrase reminder") {
                SettingsToggle("Weekly reminder", passphraseReminderEnabled) { enabled ->
                    try {
                        BackupStateStore.setPassphraseReminderEnabled(context, enabled)
                        passphraseReminderEnabled = enabled
                    } catch (failure: Exception) {
                        onMessage(failure.message ?: "Could not update the passphrase reminder.")
                    }
                }
                Text(
                    "A weekly notification reminds you to keep your backup passphrase and recovery code somewhere safe. It never includes either secret.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SettingsCard("Backup status") {
            Text(statusLabel(status), style = MaterialTheme.typography.titleSmall)
            Text("Last attempted: ${formatBackupTime(lastAttempt)}")
            Text("Last successful: ${formatBackupTime(lastSuccess)}")
            if (lastSize > 0) Text("Last backup size: ${formatBackupSize(lastSize)}")
            lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy || status == "IN_PROGRESS") {
                Spacer(Modifier.height(6.dp))
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !busy && accountEmail != null && configuredForAccount,
                modifier = Modifier.weight(1f),
                onClick = {
                    selectedForMobileOverride = false
                    requestAuthorization(BackupAction.ManualBackup)
                }
            ) { Text("Back Up Now") }
            OutlinedButton(
                enabled = !busy && accountEmail != null,
                modifier = Modifier.weight(1f),
                onClick = { requestAuthorization(BackupAction.ListRestoreFiles) }
            ) { Text("Restore") }
        }
        if (networkPolicy == "WIFI_ONLY" && accountEmail != null && configuredForAccount) {
            TextButton(
                enabled = !busy,
                onClick = { selectedForMobileOverride = true; showMobileDataConfirmation = true }
            ) { Text("Back up once using mobile data") }
        }
        TextButton(
            enabled = !busy && accountEmail != null,
            onClick = { requestAuthorization(BackupAction.ListRestoreFiles) }
        ) { Text("Backup History") }
    }

    if (showSetup) {
        BackupKeySetupDialog(
            onDismiss = { showSetup = false },
            onComplete = { created, firstId, firstAnswer, secondId, secondAnswer ->
                showSetup = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            BackupCrypto.saveLocalKey(context, created.masterKey, created.recoveryCode)
                            BackupSecurityQuestions.saveAnswers(context, firstId, firstAnswer, secondId, secondAnswer)
                            BackupStateStore.saveManifest(context, created.manifest)
                            BackupStateStore.setPendingVaultAccount(context, accountEmail.orEmpty())
                        }
                    }
                    created.masterKey.fill(0)
                    firstAnswer.fill('\u0000')
                    secondAnswer.fill('\u0000')
                    result.fold(
                        onSuccess = { requestAuthorization(BackupAction.UploadManifest) },
                        onFailure = { failure -> onMessage(failure.message ?: "Could not save encrypted backup setup.") }
                    )
                }
            }
        )
    }

    if (showDisconnectConfirmation) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirmation = false },
            title = { Text("Disconnect Google account?") },
            text = { Text("Kram will stop new uploads and automatic backup. Existing backups stay with $accountEmail and will not be deleted or transferred.") },
            confirmButton = {
                TextButton(onClick = {
                    showDisconnectConfirmation = false
                    val currentEmail = accountEmail
                    if (currentEmail == null) return@TextButton
                    busy = true
                    GoogleDriveAuthorization.revoke(context, currentEmail) { result ->
                        busy = false
                        result.fold(
                            onSuccess = {
                                BackupStateStore.disconnectAccount(context)
                                refreshState()
                            },
                            onFailure = { failure ->
                                onMessage(failure.message ?: "Google account access could not be revoked.")
                            }
                        )
                    }
                }) { Text("Disconnect") }
            },
            dismissButton = { TextButton(onClick = { showDisconnectConfirmation = false }) { Text("Cancel") } }
        )
    }

    if (confirmAccountChange) {
        AlertDialog(
            onDismissRequest = { confirmAccountChange = false },
            title = { Text("Change backup account?") },
            text = { Text("Existing backups remain associated with $accountEmail. They will not be moved or deleted. A new account needs its own encrypted backup vault.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAccountChange = false
                    val currentEmail = accountEmail
                    if (currentEmail == null) requestAuthorization(BackupAction.Connect)
                    else {
                        busy = true
                        GoogleDriveAuthorization.revoke(context, currentEmail) { result ->
                            busy = false
                            result.fold(
                                onSuccess = {
                                    BackupStateStore.disconnectAccount(context)
                                    refreshState()
                                    requestAuthorization(BackupAction.Connect)
                                },
                                onFailure = { failure ->
                                    onMessage(failure.message ?: "Google account access could not be changed.")
                                }
                            )
                        }
                    }
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { confirmAccountChange = false }) { Text("Cancel") } }
        )
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text(if (restoreFiles.isEmpty()) "No Backup Found" else "Backup History") },
            text = {
                if (restoreFiles.isEmpty()) {
                    Text("We couldn't find an existing Kram backup in this Google account.")
                } else {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        restoreFiles.take(30).forEach { file ->
                            OutlinedButton(
                                onClick = {
                                    restoreFile = file
                                    showHistory = false
                                    showPassphrasePrompt = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(file.modifiedTime ?: file.name)
                                    Text(
                                        "${formatBackupSize(file.sizeBytes)} · Manual or automatic",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Close") } }
        )
    }

    if (showPassphrasePrompt) {
        BackupPassphraseDialog(
            onDismiss = { showPassphrasePrompt = false; restoreFile = null },
            onSubmit = { passphrase ->
                val file = restoreFile
                if (file == null) {
                    passphrase.fill('\u0000')
                    onMessage("Select a backup before restoring.")
                } else {
                    showPassphrasePrompt = false
                    requestAuthorization(BackupAction.PrepareRestore(file, passphrase))
                }
            }
        )
    }

    if (showLocalRecoveryQuestions) {
        LocalRecoveryQuestionsDialog(
            questions = localRecoveryQuestions,
            onDismiss = { showLocalRecoveryQuestions = false },
            onSubmit = { firstAnswer, secondAnswer ->
                showLocalRecoveryQuestions = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            val answers = mapOf(
                                localRecoveryQuestions[0].id to firstAnswer,
                                localRecoveryQuestions[1].id to secondAnswer
                            )
                            require(BackupSecurityQuestions.verifyAnswers(context, answers)) {
                                "The recovery answers did not match."
                            }
                            val master = BackupCrypto.loadLocalMasterKey(context)
                                ?: throw IllegalStateException("This device does not have the local backup key.")
                            val currentManifest = BackupStateStore.keyManifest(context)
                                ?: throw IllegalStateException("The backup key record is missing.")
                            Result.success(master to currentManifest)
                        } catch (failure: Exception) {
                            Result.failure(failure)
                        } finally {
                            firstAnswer.fill('\u0000')
                            secondAnswer.fill('\u0000')
                        }
                    }
                    result.fold(
                        onSuccess = { (master, manifest) ->
                            localMasterKey = master
                            localKeyManifest = manifest
                            showNewPassphrase = true
                        },
                        onFailure = { failure -> onMessage(failure.message ?: "The recovery answers could not be verified.") }
                    )
                }
            }
        )
    }

    if (showNewPassphrase) {
        NewBackupPassphraseDialog(
            onDismiss = {
                localMasterKey?.fill(0)
                localMasterKey = null
                localKeyManifest = null
                showNewPassphrase = false
            },
            onSubmit = { newPassphrase ->
                val master = localMasterKey
                val oldManifest = localKeyManifest
                showNewPassphrase = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            if (master == null || oldManifest == null) {
                                throw IllegalStateException("Local backup recovery data is missing.")
                            }
                            val updated = BackupCrypto.rewrapPassphrase(oldManifest, master, newPassphrase)
                            BackupStateStore.saveManifest(context, updated)
                            Result.success(Unit)
                        } catch (failure: Exception) {
                            Result.failure(failure)
                        } finally {
                            newPassphrase.fill('\u0000')
                            master?.fill(0)
                        }
                    }
                    localMasterKey = null
                    localKeyManifest = null
                    result.fold(
                        onSuccess = { requestAuthorization(BackupAction.UploadManifest) },
                        onFailure = { failure -> onMessage(failure.message ?: "Could not reset the backup passphrase.") }
                    )
                }
            }
        )
    }

    if (showRestorePreview) preparedRestore?.let { prepared ->
        AlertDialog(
            onDismissRequest = {
                prepared.masterKey.fill(0)
                preparedRestore = null
                pendingRecoveryCode = null
                showRestorePreview = false
            },
            title = { Text("Backup integrity verified") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Created: ${formatBackupTime(prepared.archive.createdAt)}")
                    Text("App version: ${prepared.archive.appVersion}")
                    Text("Backup version: ${prepared.archive.formatVersion}")
                    Text("Reminders: ${prepared.archive.reminderCount}")
                    Text("Categories: ${prepared.archive.categoryCount}")
                    Text("Size: ${restoreFile?.sizeBytes?.let(::formatBackupSize) ?: "Unknown"}")
                    Text("Integrity: Verified")
                    Text("Restoring replaces the reminders and supported settings currently on this device.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestorePreview = false
                    pendingRecoveryCode?.let { showRecoveryWizard = true }
                }) { Text("Restore Backup") }
            },
            dismissButton = {
                TextButton(onClick = {
                    prepared.masterKey.fill(0)
                    preparedRestore = null
                    pendingRecoveryCode = null
                    showRestorePreview = false
                }) { Text("Cancel") }
            }
        )
    }

    if (showRecoveryWizard) {
        val code = pendingRecoveryCode
        if (code != null) {
            BackupRecoveryWizard(
                recoveryCode = code,
                onDismiss = {
                    preparedRestore?.masterKey?.fill(0)
                    preparedRestore = null
                    pendingRecoveryCode = null
                    showRecoveryWizard = false
                    showRestorePreview = false
                },
                onComplete = { firstId, firstAnswer, secondId, secondAnswer ->
                    val prepared = preparedRestore
                    if (prepared == null) {
                        firstAnswer.fill('\u0000')
                        secondAnswer.fill('\u0000')
                        onMessage("The selected restore data is no longer available.")
                    } else {
                        showRecoveryWizard = false
                        requestAuthorization(
                            BackupAction.ApplyRestore(
                                prepared,
                                code,
                                firstId,
                                firstAnswer,
                                secondId,
                                secondAnswer
                            )
                        )
                    }
                }
            )
        }
    }

    if (askAutomaticBackup) {
        AlertDialog(
            onDismissRequest = { askAutomaticBackup = false },
            title = { Text("Backup Restored Successfully!") },
            text = { Text("Would you like to enable Automatic Backup to keep your data safe in the future?") },
            confirmButton = {
                TextButton(onClick = {
                    BackupStateStore.setAutomaticEnabled(context, true)
                    autoBackup = true
                    askAutomaticBackup = false
                }) { Text("Yes, Enable Backup") }
            },
            dismissButton = {
                TextButton(onClick = { askAutomaticBackup = false }) { Text("No, Maybe Later") }
            }
        )
    }

    if (showMobileDataConfirmation) {
        AlertDialog(
            onDismissRequest = { showMobileDataConfirmation = false },
            title = { Text("Use mobile data for this backup?") },
            text = { Text("This one-time backup may consume your mobile internet data.") },
            confirmButton = {
                TextButton(onClick = {
                    showMobileDataConfirmation = false
                    selectedForMobileOverride = true
                    requestAuthorization(BackupAction.ManualBackup)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showMobileDataConfirmation = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BackupKeySetupDialog(
    onDismiss: () -> Unit,
    onComplete: (CreatedBackupKey, String, CharArray, String, CharArray) -> Unit
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(0) }
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var recoveryCodeInput by remember { mutableStateOf("") }
    var firstQuestion by remember { mutableStateOf(BackupSecurityQuestions.availableQuestions[0].id) }
    var secondQuestion by remember { mutableStateOf(BackupSecurityQuestions.availableQuestions[1].id) }
    var firstAnswer by remember { mutableStateOf("") }
    var secondAnswer by remember { mutableStateOf("") }
    var created by remember { mutableStateOf<CreatedBackupKey?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {
            created?.masterKey?.fill(0)
            passphrase = ""
            confirmation = ""
            recoveryCodeInput = ""
            firstAnswer = ""
            secondAnswer = ""
            onDismiss()
        },
        title = { Text(when (step) { 0 -> "Set backup passphrase"; 1 -> "Save recovery code"; else -> "Set local recovery questions" }) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (step) {
                    0 -> {
                        Text("Use at least 12 characters. This passphrase is required to restore encrypted backups on a new device.")
                        PasswordField("Backup passphrase", passphrase) { passphrase = it; error = null }
                        PasswordField("Confirm passphrase", confirmation) { confirmation = it; error = null }
                    }
                    1 -> {
                        Text("Save this random recovery code somewhere safe. It can reset your passphrase and recover backups if you forget it. Kram cannot recover it for you.")
                        SelectionContainer { Text(created?.recoveryCode.orEmpty(), style = MaterialTheme.typography.titleMedium) }
                        OutlinedTextField(
                            recoveryCodeInput,
                            { recoveryCodeInput = it; error = null },
                            label = { Text("Enter the code to confirm you saved it") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> {
                        Text("These questions are encrypted and kept only on this device. They are used together with your Android screen lock for same-device recovery; they are not included in cloud backups.")
                        QuestionPicker("First question", firstQuestion) { firstQuestion = it; error = null }
                        OutlinedTextField(firstAnswer, { firstAnswer = it; error = null }, label = { Text("Answer") }, modifier = Modifier.fillMaxWidth())
                        QuestionPicker("Second question", secondQuestion) { secondQuestion = it; error = null }
                        OutlinedTextField(secondAnswer, { secondAnswer = it; error = null }, label = { Text("Answer") }, modifier = Modifier.fillMaxWidth())
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when (step) {
                        0 -> {
                            if (passphrase.length < 12) error = "Use at least 12 characters."
                            else if (passphrase != confirmation) error = "The passphrases do not match."
                            else {
                                val candidate = passphrase.toCharArray()
                                val code = BackupCrypto.generateRecoveryCode()
                                busy = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching { BackupCrypto.createKey(candidate, code) }
                                    }
                                    candidate.fill('\u0000')
                                    passphrase = ""
                                    confirmation = ""
                                    busy = false
                                    result.fold(
                                        onSuccess = { created = it; step = 1 },
                                        onFailure = { failure -> error = failure.message ?: "Could not create the backup key." }
                                    )
                                }
                            }
                        }
                        1 -> {
                            if (recoveryCodeInput != created?.recoveryCode) error = "The recovery code does not match."
                            else if (created == null) error = "Backup key setup expired. Start again."
                            else { step = 2; recoveryCodeInput = "" }
                        }
                        else -> {
                            if (firstQuestion == secondQuestion) error = "Choose two different questions."
                            else if (firstAnswer.trim().length < 8 || secondAnswer.trim().length < 8) error = "Each answer must contain at least 8 characters."
                            else {
                                val value = created
                                if (value == null) error = "Backup key setup expired. Start again."
                                else {
                                    onComplete(
                                        value,
                                        firstQuestion,
                                        firstAnswer.toCharArray(),
                                        secondQuestion,
                                        secondAnswer.toCharArray()
                                    )
                                    created = null
                                    firstAnswer = ""
                                    secondAnswer = ""
                                }
                            }
                        }
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(if (step == 2) "Finish setup" else "Continue")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                created?.masterKey?.fill(0)
                passphrase = ""
                confirmation = ""
                recoveryCodeInput = ""
                firstAnswer = ""
                secondAnswer = ""
                onDismiss()
            }) { Text("Cancel") }
        }
    )
}

@Composable
private fun BackupRecoveryWizard(
    recoveryCode: String,
    onDismiss: () -> Unit,
    onComplete: (String, CharArray, String, CharArray) -> Unit
) {
    var codeInput by remember { mutableStateOf("") }
    var firstQuestion by remember { mutableStateOf(BackupSecurityQuestions.availableQuestions[0].id) }
    var secondQuestion by remember { mutableStateOf(BackupSecurityQuestions.availableQuestions[1].id) }
    var firstAnswer by remember { mutableStateOf("") }
    var secondAnswer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Secure this restored backup") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Save this new recovery code. It can restore your backups if you forget the passphrase.")
                SelectionContainer { Text(recoveryCode, style = MaterialTheme.typography.titleMedium) }
                OutlinedTextField(
                    codeInput,
                    { codeInput = it; error = null },
                    label = { Text("Confirm the recovery code") },
                    modifier = Modifier.fillMaxWidth()
                )
                QuestionPicker("First question", firstQuestion) { firstQuestion = it; error = null }
                OutlinedTextField(firstAnswer, { firstAnswer = it; error = null }, label = { Text("Answer") }, modifier = Modifier.fillMaxWidth())
                QuestionPicker("Second question", secondQuestion) { secondQuestion = it; error = null }
                OutlinedTextField(secondAnswer, { secondAnswer = it; error = null }, label = { Text("Answer") }, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    codeInput != recoveryCode -> error = "The recovery code does not match."
                    firstQuestion == secondQuestion -> error = "Choose two different questions."
                    firstAnswer.trim().length < 8 || secondAnswer.trim().length < 8 -> error = "Each answer must contain at least 8 characters."
                    else -> onComplete(firstQuestion, firstAnswer.toCharArray(), secondQuestion, secondAnswer.toCharArray())
                }
            }) { Text("Continue to restore") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BackupPassphraseDialog(
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter backup passphrase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The passphrase is checked locally and is never sent to Google.")
                PasswordField("Backup passphrase", passphrase) { passphrase = it; error = null }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (passphrase.length < 12) error = "Enter the passphrase used when this backup was created."
                else {
                    onSubmit(passphrase.toCharArray())
                    passphrase = ""
                }
            }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun LocalRecoveryQuestionsDialog(
    questions: List<BackupSecurityQuestion>,
    onDismiss: () -> Unit,
    onSubmit: (CharArray, CharArray) -> Unit
) {
    var firstAnswer by remember { mutableStateOf("") }
    var secondAnswer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verify recovery answers") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Both answers are checked only on this device.")
                questions.getOrNull(0)?.let { question ->
                    PasswordField(question.prompt, firstAnswer) { firstAnswer = it; error = null }
                }
                questions.getOrNull(1)?.let { question ->
                    PasswordField(question.prompt, secondAnswer) { secondAnswer = it; error = null }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (firstAnswer.isBlank() || secondAnswer.isBlank()) error = "Answer both questions."
                else {
                    onSubmit(firstAnswer.toCharArray(), secondAnswer.toCharArray())
                    firstAnswer = ""
                    secondAnswer = ""
                }
            }) { Text("Verify") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun NewBackupPassphraseDialog(
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create a new backup passphrase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This changes the passphrase for existing backups in this account. Your recovery code stays the same.")
                PasswordField("New passphrase", passphrase) { passphrase = it; error = null }
                PasswordField("Confirm passphrase", confirmation) { confirmation = it; error = null }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    passphrase.length < 12 -> error = "Use at least 12 characters."
                    passphrase != confirmation -> error = "The passphrases do not match."
                    else -> {
                        onSubmit(passphrase.toCharArray())
                        passphrase = ""
                        confirmation = ""
                    }
                }
            }) { Text("Reset passphrase") }
        },
        dismissButton = {
            TextButton(onClick = {
                passphrase = ""
                confirmation = ""
                onDismiss()
            }) { Text("Cancel") }
        }
    )
}

@Composable
private fun PasswordField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value,
        onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun QuestionPicker(label: String, selectedId: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = BackupSecurityQuestions.availableQuestions.first { it.id == selectedId }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(selected.prompt) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BackupSecurityQuestions.availableQuestions.forEach { question ->
                DropdownMenuItem(
                    text = { Text(question.prompt) },
                    onClick = { onSelect(question.id); expanded = false }
                )
            }
        }
    }
}

private fun statusLabel(status: String): String = when (status) {
    "NEVER" -> "Never backed up"
    "IN_PROGRESS" -> "Backup in progress"
    "SUCCESS" -> "Backup successful"
    "FAILED" -> "Backup failed"
    "AUTH_REQUIRED" -> "Authentication required"
    "SETUP_REQUIRED" -> "Backup setup required"
    "ACCOUNT_MISMATCH" -> "Account needs attention"
    "RESTORE_SUCCESS" -> "Restore successful"
    else -> status.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase)
}

private fun formatBackupTime(value: Long): String =
    if (value == 0L) "Never" else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(value))

private fun formatBackupSize(value: Long): String = when {
    value >= 1024L * 1024L -> "%.1f MB".format(value / (1024.0 * 1024.0))
    value >= 1024L -> "%.0f KB".format(value / 1024.0)
    else -> "$value B"
}

private fun discardAction(action: BackupAction?) {
    when (action) {
        is BackupAction.PrepareRestore -> action.passphrase.fill('\u0000')
        is BackupAction.ApplyRestore -> {
            action.prepared.masterKey.fill(0)
            action.firstAnswer.fill('\u0000')
            action.secondAnswer.fill('\u0000')
        }
        else -> Unit
    }
}

