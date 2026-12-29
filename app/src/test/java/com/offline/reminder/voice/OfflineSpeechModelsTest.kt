package com.offline.reminder.voice

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSpeechModelsTest {
    @Test
    fun languageSelectionsMapToRecognizerLocales() {
        assertEquals("hi-IN", OfflineSpeechLocale.HINDI.tag)
        assertEquals("en-IN", OfflineSpeechLocale.HINGLISH.tag)
        assertEquals("en-US", OfflineSpeechLocale.ENGLISH.tag)
    }

    @Test
    fun networkErrorsIdentifyNoOnlineFallback() {
        val message = OfflineSpeechSupport.errorMessage(
            SpeechRecognizer.ERROR_NETWORK
        )
        assertTrue(message.contains("network", ignoreCase = true))
        assertTrue(message.contains("offline", ignoreCase = true))
    }

    @Test
    fun missingAudioPermissionHasSpecificError() {
        val message = OfflineSpeechSupport.errorMessage(
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
        )
        assertTrue(message.contains("Microphone", ignoreCase = true))
        assertTrue(message.contains("permission", ignoreCase = true))
    }

    @Test
    fun networkBlockMessageRequiresAirplaneModeOrDisabledData() {
        val message = OfflineSpeechSupport.networkBlockedMessage()
        assertTrue(message.contains("Wi-Fi", ignoreCase = true))
        assertTrue(message.contains("mobile data", ignoreCase = true))
    }

    @Test
    fun offlineModeMessageDoesNotClaimGuaranteedSupport() {
        val message = OfflineSpeechSupport.offlineModeMessage()
        assertTrue(message.contains("offline-preferred", ignoreCase = true))
        assertTrue(message.contains("must be verified", ignoreCase = true))
    }
}
