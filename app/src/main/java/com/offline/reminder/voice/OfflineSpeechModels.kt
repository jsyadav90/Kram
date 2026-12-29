package com.offline.reminder.voice

enum class OfflineSpeechLocale(val label: String, val tag: String) {
    HINDI("Hindi", "hi-IN"),
    HINGLISH("Hinglish", "en-IN"),
    ENGLISH("English", "en-US")
}

enum class OfflineSpeechState {
    IDLE,
    REQUESTING_PERMISSION,
    LISTENING,
    PROCESSING,
    COMPLETED,
    CANCELLED,
    ERROR
}

object OfflineSpeechSupport {
    fun errorMessage(errorCode: Int): String = when (errorCode) {
        android.speech.SpeechRecognizer.ERROR_AUDIO -> "Could not access the microphone."
        android.speech.SpeechRecognizer.ERROR_CLIENT -> "Speech recognition stopped unexpectedly."
        android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        android.speech.SpeechRecognizer.ERROR_NETWORK,
        android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "The recognizer requested network access. Offline recognition is unavailable."
        android.speech.SpeechRecognizer.ERROR_NO_MATCH -> "No speech was recognized."
        android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognition is busy."
        android.speech.SpeechRecognizer.ERROR_SERVER,
        android.speech.SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
            "Online recognition is not permitted. No offline result was available."
        android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was detected."
        android.speech.SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "This language is not supported by the installed recognizer."
        android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "The offline language model is unavailable."
        else -> "Speech recognition is unavailable."
    }

    fun offlineModeMessage(): String =
        "Recognition is requested in offline-preferred mode. Android native recognition support must be verified on the target device."

    fun networkBlockedMessage(): String =
        "Turn off Wi-Fi and mobile data before starting offline voice recognition."
}
