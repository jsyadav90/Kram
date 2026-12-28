package com.offline.reminder.security

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offline.reminder.AppAlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import android.content.Context
import android.content.ContextWrapper
import com.offline.reminder.SettingsScreenHeader
import com.offline.reminder.SettingsPageContent
import com.offline.reminder.ThemeManager
import com.offline.reminder.SettingsIconTile
import com.offline.reminder.settingsPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun AppLockUnlockScreen(
    onUnlock: () -> Unit,
    onForgotPassword: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var method by remember { mutableStateOf(AppLockManager.preferredUnlockMethod(context)) }
    var password by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    fun selectMethod(value: String) {
        method = value
        password = ""
        pin = ""
        error = null
        runCatching { AppLockManager.setPreferredUnlockMethod(context, value) }
            .onFailure { error = it.message ?: "Could not select that unlock method." }
    }

    fun checkCredential(value: CharArray, verify: (CharArray) -> Boolean) {
        checking = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(verify(value))
                } catch (failure: Exception) {
                    Result.failure(failure)
                } finally {
                    value.fill('\u0000')
                }
            }
            checking = false
            result.fold(
                onSuccess = { valid ->
                    if (valid) onUnlock() else error = "That credential is incorrect."
                },
                onFailure = { failure ->
                    error = failure.message ?: "Could not verify the app lock credential."
                }
            )
        }
    }

    val availableMethods = buildList {
        add("PASSWORD" to "Password")
        if (AppLockManager.hasPin(context)) add("PIN" to "PIN")
        if (AppLockManager.hasPattern(context)) add("PATTERN" to "Pattern")
        if (AppLockManager.hasDeviceAuthentication(context)) add("BIOMETRIC" to "Device lock")
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Unlock MyTick", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Choose one of your configured ways to unlock.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                availableMethods.forEach { (key, label) ->
                    FilterChip(
                        selected = method == key,
                        onClick = { selectMethod(key) },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when (method) {
                "PIN" -> {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(12); error = null },
                        label = { Text("App PIN") },
                        singleLine = true,
                        enabled = !checking,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { checkCredential(pin.toCharArray()) { AppLockManager.verifyPin(context, it) } },
                        enabled = AppLockManager.isValidPin(pin.toCharArray()) && !checking,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    ) { Text(if (checking) "Checking…" else "Unlock") }
                }
                "PATTERN" -> {
                    Text("Draw your app lock pattern.", style = MaterialTheme.typography.bodyMedium)
                    PatternInput(
                        enabled = !checking,
                        onPatternComplete = { candidate ->
                            if (!AppLockManager.isValidPattern(candidate)) {
                                candidate.fill(-1)
                                error = "Connect at least 4 different dots."
                            } else {
                                checking = true
                                error = null
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        try {
                                            Result.success(AppLockManager.verifyPattern(context, candidate))
                                        } catch (failure: Exception) {
                                            Result.failure(failure)
                                        } finally {
                                            candidate.fill(-1)
                                        }
                                    }
                                    checking = false
                                    result.fold(
                                        onSuccess = { valid ->
                                            if (valid) onUnlock() else error = "That pattern is incorrect."
                                        },
                                        onFailure = { failure ->
                                            error = failure.message ?: "Could not verify the app lock pattern."
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
                "BIOMETRIC" -> Button(
                    onClick = {
                        authenticateWithDeviceAuthentication(context, onSuccess = onUnlock) { error = it }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Use device authentication") }
                else -> {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = null },
                        label = { Text("App Password") },
                        singleLine = true,
                        enabled = !checking,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { checkCredential(password.toCharArray()) { AppLockManager.verify(context, it) } },
                        enabled = password.isNotEmpty() && !checking,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    ) { Text(if (checking) "Checking…" else "Unlock") }
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            TextButton(onClick = onForgotPassword, modifier = Modifier.padding(top = 8.dp)) {
                Text("Forgot App Password? Reset with device screen lock")
            }
        }
    }
}

@Composable
fun AppLockSettingsPasswordDialog(
    onDismiss: () -> Unit,
    onForgotPassword: () -> Unit,
    onVerified: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Lock password") },
        text = {
            Column {
                Text("Enter your App Password to open App Lock settings.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = { Text("App Password") },
                    singleLine = true,
                    enabled = !checking,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                TextButton(onClick = onForgotPassword, enabled = !checking) {
                    Text("Forgot? Use device screen lock")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty() && !checking,
                onClick = {
                    val candidate = password.toCharArray()
                    checking = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            try {
                                Result.success(AppLockManager.verify(context, candidate))
                            } catch (failure: Exception) {
                                Result.failure(failure)
                            } finally {
                                candidate.fill('\u0000')
                            }
                        }
                        checking = false
                        result.fold(
                            onSuccess = { valid ->
                                if (valid) onVerified()
                                else {
                                    password = ""
                                    error = "That password is incorrect. Try again."
                                }
                            },
                            onFailure = { failure ->
                                error = failure.message ?: "Could not verify the App Password."
                            }
                        )
                    }
                }
            ) { Text(if (checking) "Checking…" else "Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AppLockSettingsPage(
    dark: Boolean,
    timeoutMinutes: Int,
    onTimeoutChange: (Int) -> Unit,
    onBack: () -> Unit,
    onForgotPassword: () -> Unit,
    onSetupCancelled: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var passwordSet by remember { mutableStateOf(AppLockManager.hasPassword(context)) }
    var pinSet by remember { mutableStateOf(AppLockManager.hasPin(context)) }
    var patternSet by remember { mutableStateOf(AppLockManager.hasPattern(context)) }
    var deviceAuthenticationSet by remember { mutableStateOf(AppLockManager.hasDeviceAuthentication(context)) }
    var passwordDialogMode by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var pendingAfterPassword by remember { mutableStateOf<String?>(null) }
    var pinDialog by remember { mutableStateOf(false) }
    var patternDialog by remember { mutableStateOf(false) }
    var patternFirst by remember { mutableStateOf<IntArray?>(null) }
    var patternMessage by remember { mutableStateOf("Draw a new pattern.") }
    var patternError by remember { mutableStateOf<String?>(null) }
    var pinValue by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val palette = settingsPalette(dark)
    val background = palette.background
    val cardColor = palette.card
    val primaryGreen = palette.primary
    val labelColor = palette.label
    val secondaryColor = palette.secondary
    val iconBackground = palette.iconBackground
    val infoBackground = ThemeManager.palette(dark).iconBackground
    val methodBorder = palette.divider

    fun closePage() {
        if (!passwordSet) onSetupCancelled() else onBack()
    }

    fun requestSecondary(method: String) {
        if (!passwordSet) {
            pendingAfterPassword = method
            passwordError = null
            passwordDialogMode = "SET"
        } else when (method) {
            "PIN" -> {
                pinValue = ""
                pinConfirm = ""
                pinError = null
                pinDialog = true
            }
            "PATTERN" -> {
                patternFirst = null
                patternMessage = "Draw a new pattern."
                patternError = null
                patternDialog = true
            }
            "DEVICE_AUTH" -> authenticateWithDeviceAuthentication(
                context,
                onSuccess = {
                    try {
                        AppLockManager.setDeviceAuthenticationEnabled(context)
                        deviceAuthenticationSet = true
                        onMessage("Device authentication is enabled.")
                    } catch (failure: Exception) {
                        onMessage(failure.message ?: "Could not enable device authentication.")
                    }
                },
                onError = onMessage
            )
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(background)
            .padding(vertical = 6.dp)
    ) {
        SettingsScreenHeader(
            title = "App Lock",
            subtitle = "Set a password, PIN, pattern or device authentication",
            dark = dark,
            onBack = ::closePage,
            trailingIcon = Icons.Default.Lock
        )
        SettingsPageContent(
            dark = dark,
            modifier = Modifier.fillMaxSize().padding(top = 76.dp),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(infoBackground, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = primaryGreen,
                        modifier = Modifier.size(25.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Set an app password first. You can then add a PIN, Pattern, or use your device’s authentication method.",
                        color = secondaryColor,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }

                AppLockMethodCard(
                    icon = Icons.Default.Lock,
                    title = "Password",
                    subtitle = "Required fallback and authorization for App Lock settings.",
                    status = if (passwordSet) "Set" else "Not set",
                    isSet = passwordSet,
                    enabled = true,
                    dark = dark,
                    borderColor = methodBorder,
                    labelColor = labelColor,
                    secondaryColor = secondaryColor,
                    iconBackground = iconBackground,
                    iconTint = primaryGreen,
                    onClick = {
                        passwordError = null
                        passwordDialogMode = if (passwordSet) "CHANGE" else "SET"
                    }
                )
                AppLockMethodCard(
                    icon = Icons.Default.Dialpad,
                    title = "PIN",
                    subtitle = "Set a 6–12 digit App PIN.",
                    status = if (!passwordSet) "Set password first" else if (pinSet) "Set" else "Not set",
                    isSet = pinSet,
                    enabled = passwordSet,
                    dark = dark,
                    borderColor = methodBorder,
                    labelColor = labelColor,
                    secondaryColor = secondaryColor,
                    iconBackground = iconBackground,
                    iconTint = primaryGreen,
                    onClick = { requestSecondary("PIN") },
                    onRemove = if (pinSet) {
                        {
                            try {
                                AppLockManager.clearPin(context)
                                pinSet = false
                                onMessage("App PIN removed.")
                            } catch (failure: Exception) {
                                onMessage(failure.message ?: "Could not remove the App PIN.")
                            }
                        }
                    } else null
                )
                AppLockMethodCard(
                    icon = Icons.Default.Gesture,
                    title = "Pattern",
                    subtitle = "Connect at least 4 different dots.",
                    status = if (!passwordSet) "Set password first" else if (patternSet) "Set" else "Not set",
                    isSet = patternSet,
                    enabled = passwordSet,
                    dark = dark,
                    borderColor = methodBorder,
                    labelColor = labelColor,
                    secondaryColor = secondaryColor,
                    iconBackground = iconBackground,
                    iconTint = primaryGreen,
                    onClick = { requestSecondary("PATTERN") },
                    onRemove = if (patternSet) {
                        {
                            try {
                                AppLockManager.clearPattern(context)
                                patternSet = false
                                onMessage("App Pattern removed.")
                            } catch (failure: Exception) {
                                onMessage(failure.message ?: "Could not remove the App Pattern.")
                            }
                        }
                    } else null
                )
                AppLockMethodCard(
                    icon = Icons.Default.Fingerprint,
                    title = "Device authentication",
                    subtitle = "Use your device’s available credential (e.g., Fingerprint, Face, or Device PIN).",
                    status = if (!passwordSet) "Set password first" else if (deviceAuthenticationSet) "Set" else "Not set",
                    isSet = deviceAuthenticationSet,
                    enabled = passwordSet,
                    dark = dark,
                    borderColor = methodBorder,
                    labelColor = labelColor,
                    secondaryColor = secondaryColor,
                    iconBackground = iconBackground,
                    iconTint = primaryGreen,
                    onClick = { requestSecondary("DEVICE_AUTH") },
                    onRemove = if (deviceAuthenticationSet) {
                        {
                            try {
                                AppLockManager.clearDeviceAuthentication(context)
                                deviceAuthenticationSet = false
                                onMessage("Device authentication removed.")
                            } catch (failure: Exception) {
                                onMessage(failure.message ?: "Could not remove device authentication.")
                            }
                        }
                    } else null
                )

                Row(
                    Modifier.fillMaxWidth()
                        .background(infoBackground, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = primaryGreen,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Android decides which configured option to show, such as fingerprint, face, PIN, pattern, or device password. MyTick does not store your device credential.",
                        color = secondaryColor,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }

                if (passwordSet) {
                    Text("Lock again", color = labelColor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(0 to "Immediately", 1 to "1 min", 5 to "5 min", 15 to "15 min").forEach { (minutes, label) ->
                            FilterChip(
                                selected = timeoutMinutes == minutes,
                                onClick = { onTimeoutChange(minutes) },
                                label = { Text(label) }
                            )
                        }
                    }
                    TextButton(onClick = onForgotPassword) { Text("Forgot App Password? Reset with device screen lock") }
                }
            }
        }
    }

    passwordDialogMode?.let { mode ->
        AppLockPasswordEditorDialog(
            mode = mode,
            busy = saving,
            errorMessage = passwordError,
            onDismiss = {
                passwordDialogMode = null
                if (!passwordSet) onSetupCancelled()
            },
            onSubmit = { current, newPassword ->
                saving = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            if (mode == "SET") AppLockManager.enable(context, newPassword)
                            else AppLockManager.changePassword(context, current ?: charArrayOf(), newPassword)
                            Result.success(Unit)
                        } catch (failure: Exception) {
                            Result.failure(failure)
                        } finally {
                            current?.fill('\u0000')
                            newPassword.fill('\u0000')
                        }
                    }
                    saving = false
                    result.fold(
                        onSuccess = {
                            passwordSet = true
                            passwordError = null
                            passwordDialogMode = null
                            AppLockSession.unlock()
                            onMessage(if (mode == "SET") "App Password is set." else "App Password changed.")
                            val pending = pendingAfterPassword
                            pendingAfterPassword = null
                            if (pending != null) requestSecondary(pending)
                        },
                        onFailure = { failure ->
                            passwordError = failure.message ?: "Could not save the App Password."
                        }
                    )
                }
            }
        )
    }

    if (pinDialog) {
        AppAlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text(if (pinSet) "Change App PIN" else "Set App PIN") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pinValue,
                        onValueChange = { pinValue = it.filter(Char::isDigit).take(12); pinError = null },
                        label = { Text("New PIN (6–12 digits)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    OutlinedTextField(
                        value = pinConfirm,
                        onValueChange = { pinConfirm = it.filter(Char::isDigit).take(12); pinError = null },
                        label = { Text("Confirm PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    pinError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !saving,
                    onClick = {
                    val enteredPin = pinValue.toCharArray()
                    val validPin = AppLockManager.isValidPin(enteredPin)
                    enteredPin.fill('\u0000')
                    if (!validPin) {
                            pinError = "Use 6 to 12 digits."
                        } else if (pinValue != pinConfirm) {
                            pinError = "PINs do not match."
                        } else {
                            val candidate = pinValue.toCharArray()
                            saving = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    try {
                                        AppLockManager.setPin(context, candidate)
                                        Result.success(Unit)
                                    } catch (failure: Exception) {
                                        Result.failure(failure)
                                    } finally {
                                        candidate.fill('\u0000')
                                    }
                                }
                                saving = false
                                result.fold(
                                    onSuccess = {
                                        pinSet = true
                                        pinDialog = false
                                        onMessage("App PIN is set.")
                                    },
                                    onFailure = { failure -> pinError = failure.message ?: "Could not save the PIN." }
                                )
                            }
                        }
                    }
                ) { Text(if (saving) "Saving…" else "Save") }
            },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("Cancel") } }
        )
    }

    if (patternDialog) {
        AppAlertDialog(
            onDismissRequest = {
                patternFirst?.fill(-1)
                patternDialog = false
            },
            title = { Text(if (patternSet) "Change App Pattern" else "Set App Pattern") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(patternMessage)
                    Spacer(Modifier.height(8.dp))
                    PatternInput(enabled = !saving) { candidate ->
                        if (!AppLockManager.isValidPattern(candidate)) {
                            patternError = "Connect at least 4 different dots."
                            patternMessage = "Draw a new pattern."
                        } else if (patternFirst == null) {
                            patternFirst = candidate.copyOf()
                            candidate.fill(-1)
                            patternMessage = "Draw the same pattern again to confirm."
                            patternError = null
                        } else if (!patternFirst!!.contentEquals(candidate)) {
                            patternFirst?.fill(-1)
                            patternFirst = null
                            candidate.fill(-1)
                            patternMessage = "Patterns did not match. Draw a new pattern."
                            patternError = "Try again."
                        } else {
                            val finalPattern = candidate.copyOf()
                            candidate.fill(-1)
                            saving = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    try {
                                        AppLockManager.setPattern(context, finalPattern)
                                        Result.success(Unit)
                                    } catch (failure: Exception) {
                                        Result.failure(failure)
                                    } finally {
                                        finalPattern.fill(-1)
                                    }
                                }
                                patternFirst?.fill(-1)
                                patternFirst = null
                                saving = false
                                result.fold(
                                    onSuccess = {
                                        patternSet = true
                                        patternDialog = false
                                        onMessage("App Pattern is set.")
                                    },
                                    onFailure = { failure ->
                                        patternError = failure.message ?: "Could not save the pattern."
                                        patternMessage = "Draw a new pattern."
                                    }
                                )
                            }
                        }
                    }
                    patternError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { patternDialog = false; patternFirst?.fill(-1) }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AppLockPasswordEditorDialog(
    mode: String,
    busy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (CharArray?, CharArray) -> Unit
) {
    var current by remember(mode) { mutableStateOf("") }
    var password by remember(mode) { mutableStateOf("") }
    var confirmation by remember(mode) { mutableStateOf("") }
    var localError by remember(mode) { mutableStateOf<String?>(null) }
    val isChange = mode == "CHANGE"

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isChange) "Change App Password" else "Set App Password") },
        text = {
            Column {
                if (isChange) OutlinedTextField(
                    current,
                    { current = it; localError = null },
                    label = { Text("Current App Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                OutlinedTextField(
                    password,
                    { password = it; localError = null },
                    label = { Text("New App Password (8+ characters)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                OutlinedTextField(
                    confirmation,
                    { confirmation = it; localError = null },
                    label = { Text("Confirm App Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                (localError ?: errorMessage)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        password.length < 8 -> localError = "Use at least 8 characters."
                        password != confirmation -> localError = "Passwords do not match."
                        isChange && current.isEmpty() -> localError = "Enter your current App Password."
                        else -> onSubmit(
                            if (isChange) current.toCharArray() else null,
                            password.toCharArray()
                        )
                    }
                }
            ) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}

@Composable
private fun AppLockMethodCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: String,
    isSet: Boolean,
    enabled: Boolean,
    dark: Boolean,
    borderColor: Color,
    labelColor: Color,
    secondaryColor: Color,
    iconBackground: Color,
    iconTint: Color,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ThemeManager.palette(dark).card)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconTile(
                icon,
                iconBackground,
                iconTint,
                size = 42.dp,
                iconSize = 23.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    color = labelColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    softWrap = true
                )
                Text(
                    subtitle,
                    color = secondaryColor,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    softWrap = true
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                status,
                Modifier.clip(androidx.compose.foundation.shape.CircleShape)
                    .background(
                        if (isSet) ThemeManager.palette(dark).selectedBackground
                        else ThemeManager.palette(dark).surfaceVariant
                    )
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                color = if (isSet) iconTint else secondaryColor,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "Configure $title",
                tint = secondaryColor,
                modifier = Modifier.size(26.dp)
            )
        }
        if (isSet && onRemove != null) {
            TextButton(
                onClick = onRemove,
                modifier = Modifier.align(Alignment.End)
            ) { Text("Remove") }
        }
    }
}

@Composable
private fun PatternInput(
    enabled: Boolean,
    onPatternComplete: (IntArray) -> Unit
) {
    var nodes by remember { mutableStateOf(emptyList<Int>()) }
    var pointer by remember { mutableStateOf<Offset?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val hitRadius = with(density) { 34.dp.toPx() }
    val dotRadius = with(density) { 8.dp.toPx() }
    val primary = MaterialTheme.colorScheme.primary
    val selectedDot = MaterialTheme.colorScheme.onPrimary
    val unselected = MaterialTheme.colorScheme.outline
    Canvas(
        Modifier.size(240.dp).pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectDragGestures(
                onDragStart = { start ->
                    val path = mutableListOf<Int>()
                    closestPatternNode(start, size.width.toFloat(), size.height.toFloat(), hitRadius)
                        ?.let { appendPatternNode(path, it) }
                    nodes = path.toList()
                    pointer = start
                },
                onDragEnd = {
                    onPatternComplete(nodes.toIntArray())
                    pointer = null
                },
                onDragCancel = {
                    nodes = emptyList()
                    pointer = null
                },
                onDrag = { change, _ ->
                    val path = nodes.toMutableList()
                    closestPatternNode(change.position, size.width.toFloat(), size.height.toFloat(), hitRadius)
                        ?.let { appendPatternNode(path, it) }
                    nodes = path
                    pointer = change.position
                    change.consume()
                }
            )
        }
    ) {
        val centers = (0..8).map { patternNodeCenter(it, size.width, size.height) }
        nodes.zipWithNext().forEach { (from, to) ->
            drawLine(primary, centers[from], centers[to], strokeWidth = dotRadius)
        }
        if (nodes.isNotEmpty() && pointer != null) {
            drawLine(primary, centers[nodes.last()], pointer!!, strokeWidth = dotRadius)
        }
        centers.forEachIndexed { index, center ->
            val selected = index in nodes
            drawCircle(
                color = if (selected) primary else unselected,
                radius = if (selected) dotRadius * 1.35f else dotRadius,
                center = center
            )
            if (selected) drawCircle(selectedDot, radius = dotRadius * 0.4f, center = center)
        }
    }
}

private fun patternNodeCenter(index: Int, width: Float, height: Float): Offset =
    Offset(width * (0.18f + (index % 3) * 0.32f), height * (0.18f + (index / 3) * 0.32f))

private fun closestPatternNode(point: Offset, width: Float, height: Float, radius: Float): Int? =
    (0..8).minByOrNull { index ->
        val center = patternNodeCenter(index, width, height)
        (center - point).getDistance()
    }?.takeIf { index ->
        (patternNodeCenter(index, width, height) - point).getDistance() <= radius
    }

private fun appendPatternNode(path: MutableList<Int>, node: Int) {
    if (node in path) return
    val previous = path.lastOrNull()
    if (previous != null) {
        val dx = node % 3 - previous % 3
        val dy = node / 3 - previous / 3
        val steps = gcd(abs(dx), abs(dy))
        if (steps > 1) {
            for (step in 1 until steps) {
                val intermediate = (previous / 3 + dy / steps * step) * 3 +
                    (previous % 3 + dx / steps * step)
                if (intermediate !in path) path.add(intermediate)
            }
        }
    }
    path.add(node)
}

private fun gcd(a: Int, b: Int): Int {
    var x = a
    var y = b
    while (y != 0) {
        val remainder = x % y
        x = y
        y = remainder
    }
    return x
}

fun authenticateWithDeviceAuthentication(
    context: Context,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val activity = context.findFragmentActivity()
    if (activity == null) {
        onError("Device authentication is unavailable in this screen.")
        return
    }
    val biometricManager = BiometricManager.from(context)
    val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
    val deviceCredentialConfigured = keyguard?.isDeviceSecure == true
    val canAuthenticate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        deviceCredentialConfigured || biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
    } else {
        deviceCredentialConfigured ||
            biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }
    if (!canAuthenticate) {
        onError("Set a device screen lock or enroll a supported biometric in Android settings first.")
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(context),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errString.toString())
            }
        }
    )
    val promptBuilder = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock MyTick")
        .setSubtitle("Verify with the authentication configured on your device")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        promptBuilder.setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
    } else {
        @Suppress("DEPRECATION")
        promptBuilder.setDeviceCredentialAllowed(true)
    }
    val promptInfo = promptBuilder.build()
    prompt.authenticate(promptInfo)
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
