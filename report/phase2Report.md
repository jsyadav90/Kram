# MyTick – Phase 2 Offline Speech Recognition POC Report

## 1. Phase 2 Status

Phase 2 implementation is complete as an **offline recognition proof-of-concept**.

This phase adds:

- Microphone entry point
- Microphone runtime permission
- Android `SpeechRecognizer` POC
- Offline-preferred recognition intent
- Partial and final transcript display
- Listening, processing, cancellation and error states
- Hindi, Hinglish and English locale choices
- Network guard to prevent recognition while network connectivity is active

This phase does **not** implement:

- NLP parser
- Date/time resolver
- Reminder clarification
- Reminder preview
- Saving voice transcripts
- Saving voice audio
- Voice encryption
- Voice database entities
- Reminder creation from voice
- Speech model bundling

Those items are outside Phase 2 and require later approval.

## 2. Files Created

| File | Purpose |
|---|---|
| `app/src/main/java/com/offline/reminder/voice/OfflineSpeechModels.kt` | Locale, state and recognition error models |
| `app/src/main/java/com/offline/reminder/voice/OfflineSpeechManager.kt` | Android native speech-recognition lifecycle and network guard |
| `app/src/main/java/com/offline/reminder/voice/OfflineSpeechDialog.kt` | Compose voice POC dialog |
| `app/src/test/java/com/offline/reminder/voice/OfflineSpeechModelsTest.kt` | Unit tests for locale and error definitions |
| `report/phase2Report.md` | This report |

## 3. Files Modified

| File | Change |
|---|---|
| `app/src/main/AndroidManifest.xml` | Added `android.permission.RECORD_AUDIO` |
| `app/src/main/java/com/offline/reminder/MainActivity.kt` | Added the microphone entry point to the Home header and integrated `OfflineSpeechDialog` |

No voice data was added to `ReminderEntity`, Room, `ReminderRepository`, `ReminderDao` or backup payloads.

## 4. Microphone Entry Point

The microphone button appears in the existing Home header next to the theme button.

Its Compose semantic label is:

- `Start offline voice recognition`

The existing MyTick theme, header and navigation remain unchanged.

**Verification:** VERIFIED on an Android emulator through UI hierarchy inspection.

## 5. Runtime Permission

Implementation:

- Manifest declares `RECORD_AUDIO`
- Permission is requested only after the user taps `Speak`
- Permission denial updates the dialog with an explicit error
- The app does not request microphone permission automatically at startup

**Verification:** VERIFIED statically

**Permission behavior on a real device:** REQUIRES REAL-DEVICE TESTING

## 6. Speech Recognition Implementation

Location:

- `app/src/main/java/com/offline/reminder/voice/OfflineSpeechManager.kt`

The manager:

- Uses Android `SpeechRecognizer`
- Uses `RecognizerIntent`
- Sets `EXTRA_PREFER_OFFLINE`
- Sets partial-result support
- Limits the result list to three alternatives
- Uses `hi-IN`, `en-IN` or `en-US`
- Handles permission, availability, listening, processing, result and error states
- Calls `destroy()` after completion, cancellation or recognition failure
- Does not start recognition while an active Wi-Fi/cellular/ethernet/VPN network is detected

Language choices:

| UI Option | Recognizer Locale |
|---|---|
| Hindi | `hi-IN` |
| Hinglish | `en-IN` |
| English | `en-US` |

Hinglish does not claim guaranteed code-switching support. Actual mixed-language recognition depends on the installed recognizer and model.

**Verification:** PARTIALLY VERIFIED

## 7. Offline Guarantee

Important finding:

- Android native `SpeechRecognizer` implementations may use remote recognition
- `EXTRA_PREFER_OFFLINE` requests offline recognition but does not guarantee it
- Android does not provide a universal guarantee that every recognizer implementation will operate without network access
- This implementation blocks start when a network is active
- Network errors returned by recognizers are converted into offline-unavailable errors

The implementation does **not** claim or prove that the Android native recognizer is fully offline on every device.

**Offline support:** NOT VERIFIED

**Airplane Mode test:** REQUIRES REAL-DEVICE TESTING

**Network traffic verification:** REQUIRES REAL-DEVICE TESTING

## 8. Network Guard

The manager checks active networks and blocks recognition for:

- Wi-Fi
- Cellular
- Ethernet
- VPN

The guard requires Android connectivity capabilities to report internet or validated access.

The intended behavior is:

1. User disables Wi-Fi and mobile data
2. User taps `Speak`
3. Recognition starts only if permission and local recognizer are available
4. If network access becomes active, recognition must not continue
5. Network/server recognizer errors are displayed as offline unavailable

**Source verification:** VERIFIED

**End-to-end network-block verification:** REQUIRES REAL-DEVICE TESTING

## 9. Transcript Handling

The dialog displays:

- Partial transcript
- Final transcript
- Listening status
- Processing status
- Completion status
- Recognition error

The transcript is currently kept only in Compose/manager memory.

It is not:

- Saved to SharedPreferences
- Saved to Room
- Saved to a file
- Included in backups
- Uploaded or transmitted
- Logged

**Verification:** VERIFIED statically

## 10. Audio Recording

No audio recording was implemented in Phase 2.

Android `SpeechRecognizer` receives microphone audio internally, but MyTick does not currently capture PCM or save a recording file.

Encrypted audio storage remains outside this phase.

**Verification:** VERIFIED

## 11. Voice-to-Reminder Flow

Not implemented in Phase 2:

- No local NLP parser
- No `ParsedReminder`
- No date/time resolver
- No clarification state machine
- No reminder preview
- No confirmation button
- No `ReminderEntity` creation
- No `ReminderViewModel.saveConfirmed` call
- No alarm scheduling call

The existing Phase 1 shared reminder pipeline remains unused by the voice POC.

**Verification:** VERIFIED

## 12. Network Audit

### Manifest

Declared now:

- `android.permission.RECORD_AUDIO`

Not declared:

- `android.permission.INTERNET`
- `android.permission.ACCESS_NETWORK_STATE`

### Source/dependency audit

No additions found for:

- Retrofit
- OkHttp
- Ktor
- Firebase
- Crashlytics
- Analytics
- HTTP clients
- WebSocket
- Voice API
- Cloud AI

No implementation in this phase transmits transcript or voice data.

**No Phase 2 voice data transmission:** VERIFIED statically

**Application-wide runtime network transmission:** NOT VERIFIED

## 13. Unit Tests

Command:

```powershell
.\gradlew.bat testDebugUnitTest
```

Result:

- `BUILD SUCCESSFUL`
- 83 tests passed
- 0 failures
- 0 errors
- 0 skipped

New Phase 2 tests:

- `app/src/test/java/com/offline/reminder/voice/OfflineSpeechModelsTest.kt`
- 5 tests
- Locale mapping
- Network error mapping
- Permission error mapping
- Network-block message
- Offline-mode disclaimer

**Verification:** VERIFIED

## 14. Debug Build

Command:

```powershell
.\gradlew.bat assembleDebug
```

Result:

- `BUILD SUCCESSFUL`
- Debug APK assembled
- 36 Gradle tasks completed or remained up to date

APK:

- `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

**Verification:** VERIFIED

## 15. Emulator UI Smoke Test

The APK was installed on:

- `emulator-5554`
- Medium Phone API 37

Observed:

- Debug app launched
- Home header remained visible
- Microphone entry point appeared
- Microphone semantic label was visible
- Offline voice dialog opened
- Hindi, Hinglish and English chips appeared
- `Ready` state appeared
- `Speak` and `Cancel` actions appeared
- Permission was granted by adb for the test
- The recognizer returned `ERROR_LANGUAGE_UNAVAILABLE` on the emulator

The emulator did not provide a verified offline language model, so actual Hindi/Hinglish/English recognition could not be validated.

**Verification:** PARTIALLY VERIFIED

## 16. Android Lint

Command:

```powershell
.\gradlew.bat lintDebug
```

Result:

- Lint failed
- 4 existing lint errors
- 83 warnings
- 1 hint

Existing lint error locations include:

- `app/src/main/java/com/offline/reminder/backup/LocalBackupStorage.kt`
- `app/src/main/java/com/offline/reminder/AlarmActivity.kt`

No reported lint error was located in the new voice package.

**Verification:** NOT PASSED due to existing unrelated issues

## 17. Instrumentation Status

No new Phase 2 Espresso instrumentation test was added.

The earlier connected Phase 1 suite ran before Phase 2 and reported emulator-specific failures in:

- Full-screen alarm visibility
- DND state
- Alarm volume behavior
- Notification posting
- Reboot alarm scheduling
- Espresso `InputManager.getInstance`

This is separate from the native voice POC and was not treated as proof of a voice implementation failure.

**Voice instrumentation:** NOT VERIFIED

**Real-device speech test:** REQUIRES REAL-DEVICE TESTING

## 18. Remaining Risks

1. Android native recognition support is not guaranteed to be on-device
2. Offline language models may be missing
3. Hindi and Hinglish recognition quality is unknown
4. Hinglish code-switching is not guaranteed by locale selection
5. The emulator has no verified language model
6. Network guard is source-verified but not real-device traffic-verified
7. Recognition may request a language download on a device-specific implementation
8. Partial recognition UI does not currently support automatic network disconnection checks while listening
9. Audio recording is not saved
10. Transcript is not saved
11. This POC does not parse or save reminders

## 19. Phase 2 Acceptance Assessment

| Acceptance Item | Status |
|---|---|
| Microphone entry point | VERIFIED |
| Runtime microphone permission | VERIFIED statically |
| Listening state | VERIFIED by UI implementation |
| Partial transcript UI | IMPLEMENTED |
| Final transcript UI | IMPLEMENTED |
| Stop and cancel | IMPLEMENTED |
| Recognition resource cleanup | IMPLEMENTED |
| Offline-preferred intent | IMPLEMENTED |
| Network guard | IMPLEMENTED |
| Hindi locale | IMPLEMENTED, real recognition not verified |
| Hinglish locale | IMPLEMENTED, real recognition not verified |
| English locale | IMPLEMENTED, real recognition not verified |
| Actual offline recognition | NOT VERIFIED |
| Hindi/Hinglish real-device accuracy | NOT VERIFIED |
| No network upload | SOURCE-VERIFIED, runtime NOT VERIFIED |

## 20. Recommended Next Phase

Phase 3 should not start automatically.

Before the next phase, the following decisions are required:

1. Select a guaranteed bundled offline ASR engine or accept native recognizer limitations
2. Select and license Hindi/multilingual models
3. Define model download/package size strategy
4. Confirm ARM64 model support
5. Decide whether transcript/audio storage belongs in Phase 3 or later
6. Approve real-device test devices and Android/OS versions

No reminder parsing or database integration was started.
