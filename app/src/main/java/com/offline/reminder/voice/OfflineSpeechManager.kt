package com.offline.reminder.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class OfflineSpeechManager(private val context: Context) {
    private val _state = MutableStateFlow(OfflineSpeechState.IDLE)
    val state: StateFlow<OfflineSpeechState> = _state.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _finalTranscript = MutableStateFlow("")
    val finalTranscript: StateFlow<String> = _finalTranscript.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var recognizer: SpeechRecognizer? = null

    fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun isRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun isNetworkConnected(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return manager.allNetworks.any { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@any false
            val hasInternet =
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val isPhysicalOrVpn =
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            hasInternet && isPhysicalOrVpn
        }
    }

    fun permissionDenied() {
        _partialTranscript.value = ""
        _finalTranscript.value = ""
        _state.value = OfflineSpeechState.ERROR
        _error.value = "Microphone permission was denied. Enable it in Android app settings to use voice recognition."
    }

    fun start(locale: OfflineSpeechLocale) {
        _error.value = null
        _partialTranscript.value = ""
        _finalTranscript.value = ""

        if (!hasMicrophonePermission()) {
            _state.value = OfflineSpeechState.REQUESTING_PERMISSION
            _error.value = "Microphone permission is required."
            return
        }
        if (!isRecognitionAvailable()) {
            _state.value = OfflineSpeechState.ERROR
            _error.value = "Offline speech recognition is not available on this device."
            return
        }
        if (isNetworkConnected()) {
            _state.value = OfflineSpeechState.ERROR
            _error.value = OfflineSpeechSupport.networkBlockedMessage()
            return
        }

        destroyRecognizer()
        val created = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = created
        created.setRecognitionListener(listener)

        val intent = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        _state.value = OfflineSpeechState.LISTENING
        created.startListening(intent)
    }

    fun stop() {
        recognizer?.stopListening()
        if (_state.value == OfflineSpeechState.LISTENING) {
            _state.value = OfflineSpeechState.PROCESSING
        }
    }

    fun cancel() {
        recognizer?.cancel()
        destroyRecognizer()
        _partialTranscript.value = ""
        _finalTranscript.value = ""
        _error.value = null
        _state.value = OfflineSpeechState.CANCELLED
    }

    fun destroy() {
        destroyRecognizer()
    }

    private fun destroyRecognizer() {
        recognizer?.destroy()
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _error.value = null
            _state.value = OfflineSpeechState.LISTENING
        }

        override fun onBeginningOfSpeech() {
            _state.value = OfflineSpeechState.LISTENING
        }

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.value = OfflineSpeechState.PROCESSING
        }

        override fun onError(errorCode: Int) {
            destroyRecognizer()
            _state.value = OfflineSpeechState.ERROR
            _error.value = OfflineSpeechSupport.errorMessage(errorCode)
        }

        override fun onResults(results: Bundle) {
            val alternatives =
                results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val transcript = alternatives.firstOrNull().orEmpty().trim()
            _partialTranscript.value = ""
            _finalTranscript.value = transcript
            destroyRecognizer()
            _state.value =
                if (transcript.isBlank()) OfflineSpeechState.ERROR
                else OfflineSpeechState.COMPLETED
            if (transcript.isBlank()) {
                _error.value = "No speech was recognized."
            }
        }

        override fun onPartialResults(partialResults: Bundle) {
            val alternatives =
                partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            _partialTranscript.value = alternatives.firstOrNull().orEmpty()
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
