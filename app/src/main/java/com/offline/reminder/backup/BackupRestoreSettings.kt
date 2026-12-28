package com.offline.reminder.backup

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.RowScope
import com.offline.reminder.AppAlertDialog
import com.offline.reminder.AppPreferencesState
import com.offline.reminder.SettingsScreenHeader
import com.offline.reminder.ThemeManager
import com.offline.reminder.SettingsPageContent
import com.offline.reminder.SettingsDropdown
import com.offline.reminder.SettingsPreferenceRow
import com.offline.reminder.SettingsSingleLineText
import com.offline.reminder.appPopupPalette
import com.offline.reminder.settingsPalette
import com.offline.reminder.settingsSwitchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun BackupRestoreSettings(
    context: Context,
    dark: Boolean,
    cleanupValue: String,
    cleanupUnit: String,
    onCleanupValueChange: (String) -> Unit,
    onCleanupUnitChange: (String) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val preferences = remember { context.getSharedPreferences("backup_state", Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(BackupStateStore.backupEnabled(context)) }
    var automaticEnabled by remember { mutableStateOf(BackupStateStore.automaticEnabled(context)) }
    var folderUri by remember { mutableStateOf(BackupStateStore.folderUri(context)) }
    var frequency by remember { mutableStateOf(BackupStateStore.frequency(context)) }
    var status by remember { mutableStateOf(BackupStateStore.status(context)) }
    var lastSuccess by remember { mutableStateOf(BackupStateStore.lastSuccess(context)) }
    var lastError by remember { mutableStateOf(BackupStateStore.lastError(context)) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showDisableConfirmation by remember { mutableStateOf(false) }
    var securityMenuExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(status == "IN_PROGRESS") }
    var disablingBackup by remember { mutableStateOf(false) }
    var pendingEnable by remember { mutableStateOf(false) }

    fun refreshState() {
        enabled = BackupStateStore.backupEnabled(context)
        automaticEnabled = BackupStateStore.automaticEnabled(context)
        folderUri = BackupStateStore.folderUri(context)
        frequency = BackupStateStore.frequency(context)
        status = BackupStateStore.status(context)
        lastSuccess = BackupStateStore.lastSuccess(context)
        lastError = BackupStateStore.lastError(context)
        busy = status == "IN_PROGRESS" || disablingBackup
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
                    if (pendingEnable) {
                        if (hasBackupSecurity(context)) {
                            BackupStateStore.setBackupEnabled(context, true)
                            enabled = true
                            automaticEnabled = BackupStateStore.automaticEnabled(context)
                            pendingEnable = false
                        } else {
                            showSecurityDialog = true
                        }
                    }
                } catch (failure: Exception) {
                    pendingEnable = false
                    onMessage(failure.message ?: "Could not use the selected backup folder.")
                }
            }
        } else if (pendingEnable) {
            pendingEnable = false
            onMessage("Local backup remains off until a folder is selected.")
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

    val folderPermissionAvailable = remember(folderUri) {
        folderUri?.let { uri ->
            context.contentResolver.persistedUriPermissions.any { permission ->
                permission.uri == uri && permission.isReadPermission && permission.isWritePermission
            }
        } ?: false
    }
    val securityConfigured = hasBackupSecurity(context)
    LaunchedEffect(enabled, folderPermissionAvailable, securityConfigured) {
        if (enabled && (!folderPermissionAvailable || !securityConfigured)) {
            BackupStateStore.setBackupEnabled(context, false)
            enabled = false
            automaticEnabled = false
            onMessage("Local backup was turned off because its folder or security setup is incomplete.")
        }
    }
    val savedCleanupValue = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        .getInt("cleanup_value", 30).coerceIn(1, 365).toString()
    val palette = settingsPalette(dark)
    val background = palette.background
    val cardColor = palette.card
    val primaryGreen = palette.primary
    val labelColor = palette.label
    val dividerColor = palette.divider
    val iconBackground = palette.iconBackground

    Box(
        Modifier.fillMaxSize()
            .background(background)
            .padding(vertical = 6.dp)
    ) {
        SettingsScreenHeader(
            title = "Data & Storage",
            subtitle = "Manage backups, storage and data cleanup",
            dark = dark,
            onBack = onBack,
            trailingIcon = Icons.Default.Storage
        )
        SettingsPageContent(
            dark = dark,
            modifier = Modifier.fillMaxSize().padding(top = 76.dp),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 22.dp)
            ) {
                BackupPreferenceRow(
                    icon = Icons.Default.SdStorage,
                    label = "Local backup",
                    description = "Local backups store reminders and saved settings in the selected folder.",
                    iconBackground = iconBackground,
                    iconTint = primaryGreen,
                    labelColor = labelColor,
                    dark = dark,
                    dividerColor = dividerColor
                ) {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { turnOn ->
                            if (turnOn) {
                                pendingEnable = true
                                when {
                                    folderUri == null || !folderPermissionAvailable -> chooseFolder()
                                    !securityConfigured -> showSecurityDialog = true
                                    else -> {
                                        try {
                                            BackupStateStore.setBackupEnabled(context, true)
                                            enabled = true
                                            automaticEnabled = BackupStateStore.automaticEnabled(context)
                                            pendingEnable = false
                                        } catch (failure: Exception) {
                                            pendingEnable = false
                                            onMessage(failure.message ?: "Could not enable Local backup.")
                                        }
                                    }
                                }
                            } else {
                                showDisableConfirmation = true
                            }
                        },
                        enabled = !busy && !pendingEnable,
                        modifier = Modifier.semantics { contentDescription = "Local backup" },
                        colors = settingsSwitchColors(primaryGreen, ThemeManager.palette(dark).disabled)
                    )
                }
                if (enabled) {
                    BackupPreferenceRow(
                        icon = Icons.Default.Folder,
                        label = "Backup folder",
                        description = "Backups are saved in a MyTick folder inside the selected Android storage location. Android requires persistent folder access so backups can remain available outside the app after uninstall. If the folder becomes unavailable, choose it again.",
                        iconBackground = iconBackground,
                        iconTint = primaryGreen,
                        labelColor = labelColor,
                        dark = dark,
                        dividerColor = dividerColor
                    ) {
                        BackupActionField(
                            value = when {
                                folderUri == null -> "Choose folder"
                                !folderPermissionAvailable -> "Access unavailable"
                                else -> "MyTick"
                            },
                            dark = dark,
                            enabled = !busy,
                            leadingIcon = Icons.Default.Folder,
                            onClick = ::chooseFolder
                        )
                    }
                    BackupPreferenceRow(
                        icon = Icons.Default.EventRepeat,
                        label = "Automatic backup",
                        description = "Immediately queues a backup after saved data changes. Daily, weekly and monthly backups use WorkManager and may be delayed while Android saves battery. Back Up Now runs a separate manual backup.",
                        iconBackground = iconBackground,
                        iconTint = primaryGreen,
                        labelColor = labelColor,
                        dark = dark,
                        dividerColor = dividerColor
                    ) {
                        BackupDropdown(
                            selected = when {
                                !automaticEnabled -> "Off"
                                frequency == "DAILY" -> "Daily"
                                frequency == "WEEKLY" -> "Weekly"
                                frequency == "MONTHLY" -> "Monthly"
                                else -> "Immediately"
                            },
                            options = listOf("Immediately", "Daily", "Weekly", "Monthly", "Off"),
                            dark = dark,
                            enabled = enabled,
                            onSelect = { selection ->
                                if (selection == "Off") {
                                    automaticEnabled = false
                                    BackupStateStore.setAutomaticEnabled(context, false)
                                } else {
                                    val selectedFrequency = when (selection) {
                                        "Daily" -> "DAILY"
                                        "Weekly" -> "WEEKLY"
                                        "Monthly" -> "MONTHLY"
                                        else -> "IMMEDIATELY"
                                    }
                                    BackupStateStore.setAutomaticEnabled(context, true)
                                    automaticEnabled = true
                                    BackupStateStore.setFrequency(context, selectedFrequency)
                                    frequency = selectedFrequency
                                }
                            }
                        )
                    }

                    Column {
                        SettingsPreferenceRow(
                            icon = Icons.Default.Layers,
                            label = "Backup status",
                            infoDescription = "Status and completion time come from the verified backup operation. Restore can be started from the app's local-backup restore flow.",
                            iconBackground = iconBackground,
                            iconTint = primaryGreen,
                            labelColor = labelColor,
                            dividerColor = dividerColor,
                            dark = dark,
                            rowMinHeight = 52.dp,
                            iconSize = 42.dp,
                            iconCornerRadius = 14.dp,
                            labelFontSize = 15.sp,
                            showDivider = false
                        ) {}
                        Spacer(Modifier.height(7.dp))
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val statusText = when (status) {
                                "SUCCESS" -> if (lastSuccess > 0L) {
                                    "Last backup: ${formatBackupTime(lastSuccess)}"
                                } else {
                                    "Backup completed"
                                }
                                "IN_PROGRESS" -> "Backup in progress"
                                "FAILED" -> lastError ?: "Backup failed"
                                "SETUP_REQUIRED" -> "Setup required"
                                else -> "Never backed up"
                            }
                            val statusIcon = when (status) {
                                "SUCCESS" -> Icons.Default.CheckCircle
                                "IN_PROGRESS" -> null
                                "FAILED" -> Icons.Default.ErrorOutline
                                "SETUP_REQUIRED" -> Icons.Default.Warning
                                else -> Icons.Default.Cloud
                            }
                            val statusTint = when (status) {
                                "FAILED", "SETUP_REQUIRED" -> ThemeManager.palette(dark).error
                                else -> primaryGreen
                            }
                            Row(
                                Modifier.weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(ThemeManager.palette(dark).selectedBackground)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (status == "IN_PROGRESS") {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = primaryGreen,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(statusIcon ?: Icons.Default.Cloud, null, tint = statusTint, modifier = Modifier.size(21.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    statusText,
                                    color = if (status == "FAILED" || status == "SETUP_REQUIRED") statusTint else labelColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            Box(Modifier.width(1.dp).height(32.dp).background(dividerColor))
                            Button(
                                enabled = enabled && !busy && folderPermissionAvailable &&
                                    BackupStateStore.backupReady(context),
                                onClick = {
                                    busy = true
                                    BackupStateStore.markAttempt(context)
                                    BackupScheduler.enqueueManual(context)
                                },
                                modifier = Modifier.weight(0.9f).height(46.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = primaryGreen)
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = ThemeManager.palette(dark).onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (busy) "Backing up" else "Back Up Now",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        Modifier.padding(top = 8.dp),
                        color = dividerColor,
                        thickness = 1.dp
                    )
                    BackupPreferenceRow(
                        icon = Icons.Default.Security,
                        label = "Backup security",
                        description = "Backup archives are encrypted. The passkey protects access to their encryption key; losing it and enough recovery answers can make an archive unrecoverable.",
                        iconBackground = iconBackground,
                        iconTint = primaryGreen,
                        labelColor = labelColor,
                        dark = dark,
                        dividerColor = dividerColor
                    ) {
                        Box {
                            BackupActionField(
                                value = if (securityConfigured) "Enabled (Password set)" else "Disabled",
                                dark = dark,
                                enabled = !busy,
                                onClick = { securityMenuExpanded = true }
                            )
                            DropdownMenu(
                                expanded = securityMenuExpanded,
                                onDismissRequest = { securityMenuExpanded = false },
                                modifier = Modifier.widthIn(min = 180.dp, max = 240.dp),
                                containerColor = appPopupPalette(dark).surface
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (securityConfigured) "Change password or recovery" else "Enable password protection"
                                        )
                                    },
                                    onClick = {
                                        securityMenuExpanded = false
                                        showSecurityDialog = true
                                    }
                                )
                            }
                        }
                    }
                }
                BackupPreferenceRow(
                    icon = Icons.Default.Delete,
                    label = "Auto-delete completed reminders",
                    description = "Only completed reminders are affected. The retention period starts from their completion date. Deleted reminders may not be recoverable; pending reminders and future recurring occurrences are kept.",
                    iconBackground = iconBackground,
                    iconTint = primaryGreen,
                    labelColor = labelColor,
                    dark = dark,
                    dividerColor = dividerColor,
                    showDivider = false
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = cleanupValue,
                            onValueChange = { input ->
                                val entered = input.filter(Char::isDigit).take(3)
                                if (entered.isEmpty() || entered.toIntOrNull()?.let { it in 1..365 } == true) {
                                    onCleanupValueChange(entered)
                                }
                            },
                            modifier = Modifier.width(64.dp)
                                .heightIn(min = 56.dp)
                                .onFocusChanged { focus ->
                                    if (!focus.isFocused && cleanupValue.isBlank()) {
                                        onCleanupValueChange(savedCleanupValue)
                                    }
                                },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = primaryGreen,
                                unfocusedBorderColor = ThemeManager.palette(dark).border,
                                focusedTextColor = labelColor,
                                unfocusedTextColor = labelColor,
                                focusedContainerColor = cardColor,
                                unfocusedContainerColor = cardColor
                            )
                        )
                        BackupDropdown(
                            selected = cleanupUnit.lowercase().replaceFirstChar { it.uppercase() },
                            options = listOf("Days", "Months", "Years"),
                            dark = dark,
                            modifier = Modifier.width(86.dp),
                            onSelect = { selected ->
                                onCleanupUnitChange(selected.uppercase())
                            }
                        )
                    }
                }
            }
        }
    }

    if (showDisableConfirmation) {
        AppAlertDialog(
            onDismissRequest = { showDisableConfirmation = false },
            title = {
                BackupDialogTitle(
                    title = "Turn off local backup?",
                    icon = Icons.Default.CloudOff,
                    dark = dark
                )
            },
            text = {
                val palette = settingsPalette(dark)
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ThemeManager.palette(dark).surfaceVariant)
                        .border(1.dp, palette.outline.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BackupWarningLine(
                        icon = Icons.Default.NotificationsOff,
                        text = "Automatic and manual backups will be disabled.",
                        dark = dark,
                        destructive = true
                    )
                    BackupWarningLine(
                        icon = Icons.Default.Key,
                        text = "This device's saved passphrase and recovery-question setup will be removed.",
                        dark = dark
                    )
                    BackupWarningLine(
                        icon = Icons.Default.Storage,
                        text = "Existing backup files will be kept, but restoring them requires the old passphrase and recovery answers.",
                        dark = dark
                    )
                    BackupWarningLine(
                        icon = Icons.Default.Refresh,
                        text = "Enabling Local backup again requires setting a new passphrase and recovery questions.",
                        dark = dark
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                    showDisableConfirmation = false
                    disablingBackup = true
                    busy = true
                    try {
                        BackupStateStore.setBackupEnabled(context, false)
                        enabled = false
                        automaticEnabled = false
                    } catch (failure: Exception) {
                        disablingBackup = false
                        refreshState()
                        onMessage(failure.message ?: "Could not turn off Local backup.")
                        return@Button
                    }
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                BackupStateStore.clearBackupSecurity(context)
                            }
                        } catch (failure: Exception) {
                            onMessage(failure.message ?: "Could not remove backup security settings.")
                        } finally {
                            disablingBackup = false
                            refreshState()
                        }
                    }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appPopupPalette(dark).accent,
                        contentColor = ThemeManager.palette(dark).onPrimary
                    )
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Turn off")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDisableConfirmation = false },
                    shape = CircleShape
                ) { Text("Cancel") }
            }
        )
    }

    if (showSecurityDialog) {
        BackupSecurityDialog(
            context = context,
            setupMode = !hasBackupSecurity(context),
            onDismiss = {
                showSecurityDialog = false
                if (pendingEnable) {
                    pendingEnable = false
                    onMessage("Local backup remains off until passkey and recovery questions are set.")
                }
            },
            onComplete = { message ->
                showSecurityDialog = false
                if (pendingEnable) {
                    try {
                        BackupStateStore.setBackupEnabled(context, true)
                        enabled = true
                        automaticEnabled = BackupStateStore.automaticEnabled(context)
                        pendingEnable = false
                        onMessage("Local backup is enabled. $message")
                    } catch (failure: Exception) {
                        pendingEnable = false
                        onMessage(failure.message ?: "Backup security was saved, but Local backup could not be enabled.")
                    }
                } else {
                    onMessage(message)
                }
            }
        )
    }
}

@Composable
private fun BackupDialogTitle(
    title: String,
    icon: ImageVector,
    dark: Boolean
) {
    val palette = settingsPalette(dark)
    val accent = appPopupPalette(dark).accent
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(palette.iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(23.dp))
        }
        Text(
            title,
            Modifier.weight(1f),
            color = palette.label,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif
        )
    }
}

@Composable
private fun BackupInfoBanner(text: String, dark: Boolean) {
    val palette = settingsPalette(dark)
    val accent = appPopupPalette(dark).accent
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.iconBackground)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(20.dp)
        )
        Text(text, color = palette.label, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun BackupWarningLine(
    icon: ImageVector,
    text: String,
    dark: Boolean,
    destructive: Boolean = false
) {
    val palette = settingsPalette(dark)
    val accent = appPopupPalette(dark).accent
    val theme = ThemeManager.palette(dark)
    val iconTint = if (destructive) theme.error else accent
    val iconBackground = if (destructive) theme.errorContainer else palette.iconBackground
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(21.dp))
        }
        Text(text, Modifier.weight(1f), color = palette.label, fontSize = 13.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun BackupPreferenceRow(
    icon: ImageVector,
    label: String,
    description: String,
    iconBackground: Color,
    iconTint: Color,
    labelColor: Color,
    dark: Boolean,
    dividerColor: Color,
    showDivider: Boolean = true,
    control: @Composable RowScope.() -> Unit
) {
    SettingsPreferenceRow(
        icon = icon,
        label = label,
        infoDescription = description,
        iconBackground = iconBackground,
        iconTint = iconTint,
        labelColor = labelColor,
        dividerColor = dividerColor,
        dark = dark,
        rowMinHeight = 70.dp,
        rowVerticalPadding = 7.dp,
        iconSize = 42.dp,
        iconCornerRadius = 14.dp,
        leadingSpacing = 10.dp,
        labelFontSize = 15.sp,
        infoButtonSize = 30.dp,
        infoIconSize = 18.dp,
        infoCloseLabel = "Got it",
        showDivider = showDivider
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            content = control
        )
    }
}

@Composable
private fun BackupActionField(
    value: String,
    dark: Boolean,
    enabled: Boolean,
    leadingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    val theme = ThemeManager.palette(dark)
    val foreground = theme.textPrimary
    val surface = theme.controlSurface
    val borderColor = theme.border
    Row(
        Modifier.widthIn(min = 112.dp, max = 156.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surface)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leadingIcon?.let {
            Icon(it, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        SettingsSingleLineText(
            text = value,
            modifier = Modifier.weight(1f),
            color = foreground,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.SansSerif
        )
        Icon(
            Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = foreground,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun BackupDropdown(
    selected: String,
    options: List<String>,
    dark: Boolean,
    modifier: Modifier = Modifier.width(148.dp),
    enabled: Boolean = true,
    onSelect: (String) -> Unit
) {
    SettingsDropdown(
        selected = selected,
        options = options,
        dark = dark,
        onSelect = onSelect,
        modifier = modifier,
        height = 52.dp,
        cornerRadius = 14.dp,
        horizontalPadding = 10.dp,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        arrowSize = 20.dp,
        enabled = enabled
    )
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
        AppAlertDialog(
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
        AppAlertDialog(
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
        AppAlertDialog(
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
            },
            showCloseButton = false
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
    val dark = AppPreferencesState.darkMode.value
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
    var passkeyValidationAttempted by remember { mutableStateOf(false) }
    var questionValidationAttempted by remember { mutableStateOf(false) }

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

    fun continueToQuestions() {
        passkeyValidationAttempted = true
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

    fun saveSetupQuestions() {
        questionValidationAttempted = true
        error = validateQuestionDrafts()?.let { "Fix the highlighted recovery fields." }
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

    val helperText = when {
        selectedTab == 0 && setupMode -> "Set the passkey first. It must be 6–18 characters."
        selectedTab == 0 && !passkeyCredentialVerified ->
            "Verify your current passkey, or use recovery answers if you forgot it."
        selectedTab == 0 -> "Your current credential is verified. Set a new passkey to continue."
        setupMode -> "Set two questions and answers. A third is optional; recovery accepts any two correct answers."
        !currentAnswersVerified -> "Enter your current answers. At least two must be correct."
        else -> "Enter replacement questions and answers."
    }

    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            BackupDialogTitle(
                title = if (setupMode) "Set backup security" else "Update backup security",
                icon = Icons.Default.Lock,
                dark = dark
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val popupPalette = appPopupPalette(dark)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(CircleShape)
                        .background(popupPalette.field)
                        .border(1.dp, popupPalette.outline, CircleShape)
                        .padding(3.dp)
                ) {
                    listOf("Passkey", "Questions").forEachIndexed { index, label ->
                        val selected = selectedTab == index
                        val enabled = !busy && (!setupMode || index == 0 || passkeyReady)
                        Box(
                            Modifier.weight(1f)
                                .clip(CircleShape)
                                .background(if (selected) popupPalette.accent else Color.Transparent)
                                .clickable(enabled = enabled) { selectedTab = index }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (selected) ThemeManager.palette(dark).onPrimary else popupPalette.accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                BackupInfoBanner(helperText, dark)

                if (selectedTab == 0 && setupMode) {
                    PasswordField(
                        label = "New passkey",
                        value = passkey,
                        errorMessage = if (passkeyValidationAttempted && passkey.length !in 6..18) {
                            "Use 6–18 characters."
                        } else null
                    ) {
                        passkey = it.take(18)
                        passkeyReady = false
                        error = null
                    }
                    PasswordField(
                        label = "Confirm passkey",
                        value = passkeyConfirmation,
                        errorMessage = if (passkeyValidationAttempted &&
                            passkey != passkeyConfirmation
                        ) {
                            "Passkeys do not match."
                        } else null
                    ) {
                        passkeyConfirmation = it.take(18)
                        passkeyReady = false
                        error = null
                    }
                } else if (selectedTab == 0) {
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
                        Button(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = CircleShape,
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
                        Button(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = CircleShape,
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
                    drafts.take(if (includeThird) 3 else 2).forEachIndexed { index, draft ->
                        RecoveryQuestionFields(
                            number = index + 1,
                            prompt = draft.prompt,
                            answer = draft.answer,
                            confirmation = draft.confirmation,
                            showErrors = questionValidationAttempted,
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
                    BackupInfoBanner(
                        "Answers must be at least 8 characters. Use private questions and answers that are difficult to guess.",
                        dark
                    )
                } else if (!currentAnswersVerified) {
                    currentPrompts.forEach { prompt ->
                        PasswordField(prompt.prompt, currentAnswers[prompt.index].orEmpty()) { value ->
                            currentAnswers = currentAnswers + (prompt.index to value.take(128))
                            error = null
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = CircleShape,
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
                    drafts.take(if (includeThird) 3 else 2).forEachIndexed { index, draft ->
                        RecoveryQuestionFields(
                            number = index + 1,
                            prompt = draft.prompt,
                            answer = draft.answer,
                            confirmation = draft.confirmation,
                            showErrors = questionValidationAttempted,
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
                    Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = CircleShape,
                        enabled = !busy,
                        onClick = {
                            questionValidationAttempted = true
                            error = validateQuestionDrafts()?.let { "Fix the highlighted recovery fields." }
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
        confirmButton = {
            if (setupMode && selectedTab == 0) {
                Button(
                    enabled = !busy,
                    onClick = ::continueToQuestions,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appPopupPalette(dark).accent,
                        contentColor = ThemeManager.palette(dark).onPrimary
                    )
                ) { Text("Continue to questions") }
            } else if (setupMode && selectedTab == 1) {
                Button(
                    enabled = !busy,
                    onClick = ::saveSetupQuestions,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appPopupPalette(dark).accent,
                        contentColor = ThemeManager.palette(dark).onPrimary
                    )
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Save")
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = !busy,
                onClick = onDismiss,
                shape = CircleShape
            ) { Text("Cancel") }
        }
    )
}

@Composable
private fun RecoveryQuestionFields(
    number: Int,
    prompt: String,
    answer: String,
    confirmation: String,
    showErrors: Boolean = false,
    onPromptChange: (String) -> Unit,
    onAnswerChange: (String) -> Unit,
    onConfirmationChange: (String) -> Unit
) {
    Text("Recovery question $number", style = MaterialTheme.typography.titleSmall)
    val promptError = showErrors && prompt.isBlank()
    val answerError = showErrors && answer.length !in 8..128
    val confirmationError = showErrors && (
        confirmation.isEmpty() || confirmation != answer
    )
    OutlinedTextField(
        value = prompt,
        onValueChange = onPromptChange,
        label = { Text("Your question") },
        isError = promptError,
        supportingText = if (promptError) {
            { Text("Enter a recovery question.") }
        } else null,
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    PasswordField(
        label = "Answer (8–128 characters)",
        value = answer,
        errorMessage = if (answerError) "Answer must be 8–128 characters." else null,
        onValueChange = onAnswerChange
    )
    PasswordField(
        label = "Confirm answer",
        value = confirmation,
        errorMessage = if (confirmationError) {
            if (confirmation.isEmpty()) "Confirm this recovery answer." else "Answers do not match."
        } else null,
        onValueChange = onConfirmationChange
    )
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
    AppAlertDialog(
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
    AppAlertDialog(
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
    AppAlertDialog(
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

@Composable
private fun PasswordField(
    label: String,
    value: String,
    errorMessage: String? = null,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        isError = errorMessage != null,
        supportingText = errorMessage?.let { message -> { Text(message) } },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}
