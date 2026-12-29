package com.offline.reminder.voice

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun OfflineSpeechDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { OfflineSpeechManager(context.applicationContext) }
    val state by manager.state.collectAsState()
    val partialTranscript by manager.partialTranscript.collectAsState()
    val finalTranscript by manager.finalTranscript.collectAsState()
    val error by manager.error.collectAsState()
    var locale by remember { mutableStateOf(OfflineSpeechLocale.HINGLISH) }

    DisposableEffect(manager) {
        onDispose { manager.destroy() }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) manager.start(locale)
            else manager.permissionDenied()
        }

    fun startListening() {
        if (!manager.hasMicrophonePermission()) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            manager.start(locale)
        }
    }

    AlertDialog(
        onDismissRequest = {
            manager.cancel()
            onDismiss()
        },
        title = { Text("Offline Voice POC") },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Tap the microphone only when Wi-Fi and mobile data are disabled.",
                    style = MaterialTheme.typography.bodyMedium
                )

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OfflineSpeechLocale.entries.forEach { option ->
                        FilterChip(
                            selected = locale == option,
                            onClick = { locale = option },
                            label = { Text(option.label) },
                            enabled = state != OfflineSpeechState.LISTENING &&
                                state != OfflineSpeechState.PROCESSING
                        )
                    }
                }

                Text(
                    when (state) {
                        OfflineSpeechState.IDLE -> "Ready"
                        OfflineSpeechState.REQUESTING_PERMISSION -> "Microphone permission required"
                        OfflineSpeechState.LISTENING -> "Listening..."
                        OfflineSpeechState.PROCESSING -> "Processing..."
                        OfflineSpeechState.COMPLETED -> "Recognition complete"
                        OfflineSpeechState.CANCELLED -> "Cancelled"
                        OfflineSpeechState.ERROR -> "Recognition unavailable"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                val shownTranscript = finalTranscript.ifBlank { partialTranscript }
                if (shownTranscript.isNotBlank()) {
                    Text(
                        "Transcript",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        shownTranscript,
                        Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Text(
                    OfflineSpeechSupport.offlineModeMessage(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state == OfflineSpeechState.LISTENING ||
                    state == OfflineSpeechState.PROCESSING
                ) {
                    TextButton(onClick = { manager.stop() }) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Stop")
                    }
                } else {
                    TextButton(onClick = ::startListening) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Speak")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                manager.cancel()
                onDismiss()
            }) {
                Text("Cancel")
            }
        }
    )
}
