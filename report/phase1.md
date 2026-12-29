# MyTick – Phase 1 Architecture Preparation Report

## 1. Phase 0 Approval Acknowledgement

Phase 0 approval is acknowledged.

Phase 1 was limited to architecture preparation. No speech recognition, microphone UI, NLP parser, audio recording, voice encryption, voice database entity, voice settings or speech model work was implemented.

## 2. Inspection Scope

Verified against the current source code, not only the earlier audit report.

### Files inspected

- `app/src/main/java/com/offline/reminder/MainActivity.kt`
- `app/src/main/java/com/offline/reminder/ReminderRepository.kt`
- `app/src/main/java/com/offline/reminder/ReminderScheduler.kt`
- `app/src/main/java/com/offline/reminder/ReminderReceiver.kt`
- `app/src/main/java/com/offline/reminder/RecurrenceEngine.kt`
- `app/src/main/java/com/offline/reminder/SnoozeReceiver.kt`
- `app/src/main/java/com/offline/reminder/StopReceiver.kt`
- `app/src/main/java/com/offline/reminder/BootReceiver.kt`
- `app/src/main/java/com/offline/reminder/AlarmPlaybackService.kt`
- `app/src/main/java/com/offline/reminder/AlarmActivity.kt`
- `app/src/main/java/com/offline/reminder/data/ReminderEntity.kt`
- `app/src/main/java/com/offline/reminder/data/ReminderDao.kt`
- `app/src/main/java/com/offline/reminder/data/ReminderDatabase.kt`
- `app/src/main/java/com/offline/reminder/backup/BackupCrypto.kt`
- `app/src/main/java/com/offline/reminder/security/AppLockManager.kt`
- `app/src/main/AndroidManifest.xml`
- `app/build.gradle.kts`
- Existing unit and instrumentation test files

## 3. Files Created

| File | Purpose |
|---|---|
| `app/src/main/java/com/offline/reminder/common/ReminderValidator.kt` | Shared title, description, schedule, due date, repeat, weekday and duplicate validation |
| `app/src/main/java/com/offline/reminder/common/ReminderEntityFactory.kt` | Shared `ReminderEntity` construction and edit metadata preservation |
| `app/src/main/java/com/offline/reminder/common/ReminderIdGenerator.kt` | Long-primary-key ID generation with existing-ID collision avoidance |
| `app/src/main/java/com/offline/reminder/common/ReminderPendingIntentIds.kt` | Mixed identity request codes and backward-compatible legacy request codes |
| `app/src/test/java/com/offline/reminder/common/ReminderPhase1Test.kt` | Focused Phase 1 architecture tests |
| `report/report.md` | Previous complete project report |
| `report/phase1.md` | This Phase 1 report |

No voice package, voice entity, database migration or speech dependency was created.

## 4. Files Modified

| File | Change |
|---|---|
| `app/src/main/java/com/offline/reminder/MainActivity.kt` | Added shared validator/entity-builder imports; added `saveConfirmed` and `updateConfirmed`; changed manual Add/Edit and reactivation save calls to use the confirmed pipeline; replaced Add/Edit save-block validation and entity construction with shared helpers |
| `app/src/main/java/com/offline/reminder/ReminderScheduler.kt` | Added action and URI identity to alarm PendingIntents; added collision-mixed request codes; added cancellation of current and legacy PendingIntents |
| `report/report.md` | Report organization moved to the `report` folder |
| `report/phase1.md` | Final report content added |

## 5. Existing Manual Behavior Preserved

The manual Add/Edit flow still:

- Requires a title
- Limits title and description lengths
- Rejects past schedules
- Rejects due dates before the reminder schedule
- Preserves custom interval behavior
- Requires weekdays for weekly/custom-weekly reminders
- Rejects repeat ends before the first reminder
- Rejects active same-title/same-minute duplicates
- Preserves edit recurrence metadata and skipped occurrence dates
- Uses the existing ViewModel, repository, DAO, Room database and scheduler

No existing manual UI layout or theme was redesigned.

## 6. Shared Validation Implementation

Location:

- `app/src/main/java/com/offline/reminder/common/ReminderValidator.kt`

Functions:

- `validateRequiredTitle`
- `validateTitleLength`
- `validateDescriptionLength`
- `validateFutureSchedule`
- `validateDueDate`
- `validateRepeatInterval`
- `validateWeekdaySelection`
- `validateRepeatEnd`
- `isDuplicate`
- `validate`

The manual dialog now calls `ReminderValidator.validate(...)` once and maps the resulting error flags back to the existing Compose UI error states.

Future voice code can use the same `ReminderValidationInput` and `ReminderValidationResult` types.

**Verification:** VERIFIED

## 7. Shared Entity Construction

Location:

- `app/src/main/java/com/offline/reminder/common/ReminderEntityFactory.kt`

`ReminderEntityDraft` carries:

- Title
- Description
- Scheduled date/time
- Timezone
- Due date
- Alarm type
- Notification state
- Sound
- Vibration
- Ringtone URI
- Priority
- Recurrence type
- Interval
- Weekdays
- Monthly/yearly recurrence fields
- Repeat end
- Snooze minutes
- Optional maximum occurrences

`ReminderEntityFactory.build` preserves existing edit fields including:

- ID
- Occurrence count
- Snoozed state
- Snooze count
- Active/completed state
- Completion metadata
- Dismissed state
- Created timestamp
- Skipped occurrence dates

The manual Add/Edit dialog now uses this builder.

**Verification:** VERIFIED

## 8. ID Generation

Location:

- `app/src/main/java/com/offline/reminder/common/ReminderIdGenerator.kt`

The generator:

- Keeps the existing `Long` primary key
- Builds from the current epoch time in the previous-generation-compatible millisecond scale
- Tracks the last ID in process memory
- Checks existing reminder IDs
- Advances until a non-used candidate is found
- Leaves existing reminder IDs unchanged

For multiple reminders, existing reminder data is supplied by the editor, so the generated candidate is checked against the current reminder list.

This is collision-conscious but still requires a database uniqueness guarantee if concurrent save pipelines are introduced. Room currently uses `OnConflictStrategy.REPLACE` for insert, which may replace a conflicting row even if IDs collide. Phase 1 does not alter database behavior.

**Verification:** VERIFIED by unit test

**Real-device concurrency verification:** NOT VERIFIED

## 9. Confirmed Save Pipeline

Added in `ReminderViewModel`:

- `saveConfirmed`
- `updateConfirmed`

Manual Add/Edit now calls these methods instead of the older `save`/`update` entry points.

The pipeline remains:

```text
Add/Edit UI
  -> Shared Validator
  -> Shared Entity Factory
  -> ReminderViewModel.saveConfirmed/updateConfirmed
  -> ReminderRepository
  -> ReminderDao
  -> ReminderDatabase
  -> ReminderScheduler
  -> Home / Calendar
```

The existing `save` and `update` methods remain for compatibility with existing call sites.

**Verification:** VERIFIED statically and by successful Kotlin compilation

**Real-device save/edit UI verification:** PARTIALLY VERIFIED; separate emulator suite had unrelated failures

## 10. PendingIntent Safety

Location:

- `app/src/main/java/com/offline/reminder/ReminderScheduler.kt`
- `app/src/main/java/com/offline/reminder/common/ReminderPendingIntentIds.kt`

### Finding

The original implementation used:

- `reminder.id.toInt()` for the broadcast request code
- `reminder.id.toInt() + 700000` for the alarm activity request code

Nearby or unrelated IDs could therefore produce the same or related Int request codes. Alarm identity also needed stronger Intent identity.

### Implemented safe correction

- Stable mixed Long-derived request codes for the alarm and alarm activity
- Unique `action` values
- Unique URI data:
  - `mytick://reminder/<id>`
  - `mytick://alarm/<id>`
- Cancellation of the current PendingIntent
- Cancellation of the legacy broadcast request code
- Cancellation of the legacy alarm activity request code

This preserves existing IDs and cancellation compatibility while reducing request-code collisions.

It does not change:

- AlarmManager trigger behavior
- `ReminderReceiver`
- Snooze behavior
- Stop behavior
- Recurrence behavior
- Playback service behavior
- Existing reminder data

**Verification:** VERIFIED statically and by unit test

**Real-device alarm-cancel/schedule verification:** REQUIRES REAL-DEVICE TESTING

## 11. Database Compatibility

`ReminderDatabase` remains:

- Database name: `offline_reminders.db`
- Database version: `5`
- Entity: `ReminderEntity` only
- Migration path: `1 → 2 → 3 → 4 → 5`
- `fallbackToDestructiveMigration(false)`

No voice entity, migration or schema change was added.

**Verification:** VERIFIED

## 12. Network and External Communication Audit

### Manifest

Verified absent:

- `android.permission.RECORD_AUDIO`
- `android.permission.INTERNET`
- `android.permission.ACCESS_NETWORK_STATE`

### Dependencies

No Retrofit, OkHttp, Ktor, Firebase, Crashlytics or Analytics dependency was found in the Gradle manifests or source search.

The only HTTP-like result found was the false-positive media playback `setPlaybackToRemote(provider)` call, which is Android MediaSession API usage, not network communication.

### Voice policy

No voice network code or voice API was introduced. No network dependency was added.

**Zero network transmission claim:** NOT VERIFIED

Network-zero verification requires:

- Airplane Mode test
- Wi-Fi/mobile data disabled test
- App-originated traffic monitoring
- Network fallback test
- Future voice engine testing

The source audit confirms that no voice transmission or network voice dependency exists in Phase 1.

## 13. Unit Tests

Command:

```powershell
.\gradlew.bat testDebugUnitTest
```

Result:

- `BUILD SUCCESSFUL`
- 78 tests passed
- 0 failures
- 0 errors
- 0 skipped

Phase 1 test class:

- `app/src/test/java/com/offline/reminder/common/ReminderPhase1Test.kt`
- 8 tests
- Future/due date validation
- Duplicate detection
- Weekly/custom repeat validation
- Repeat interval validation
- Title/description limits
- Repeat-end validation
- Collision-conscious ID generation
- Entity edit metadata preservation
- PendingIntent request-code separation

Existing unit suites for recurrence, backup, App Lock, manual time, theme and sections also passed.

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

Compile warnings remain for existing deprecated APIs and icons.

**Verification:** VERIFIED

## 15. Instrumentation Tests

Command:

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

Device used:

- `emulator-5554`
- Medium Phone API 37

Result:

- 14 tests started
- 6 passed
- 8 failed
- 0 skipped

Passed classes/tests:

- `AlarmSoundTest`
- `AlarmPlaybackTest` had 1 of 2 tests pass
- `AutoSnoozeReceiverTest`
- `CleanupDataTest`
- `ReminderMigrationTest`
- `NotificationActionTest` had 1 of 2 tests pass
- `RebootRecoveryTest` had 1 of 2 tests pass
- Other package tests according to the generated Gradle report

Main reported failures:

1. Full-screen lock-screen visibility not available in the emulator configuration
2. DND state not active in the emulator
3. Volume-down alarm behavior not reflected as expected
4. Notification posting not observed
5. Future alarm clock not reported as scheduled
6. Compose/ESPresso `InputManager.getInstance` API incompatibility in three UI tests

These failures need real-device/emulator configuration follow-up. They are not presented as Phase 1 code failures until isolated and rerun.

**Verification:** PARTIALLY VERIFIED

**Real-device alarm/UI verification:** REQUIRES REAL-DEVICE TESTING

## 16. Android Lint

Command:

```powershell
.\gradlew.bat lintDebug
```

Result:

- Failed due to 4 existing lint errors
- 83 warnings
- 1 hint

The 4 errors are in:

- `backup/LocalBackupStorage.kt` due to `takePersistableUriPermission` flag typing
- `AlarmActivity.kt` due to restricted `dispatchKeyEvent` use

No lint error was reported in the new `common` package or PendingIntent identity helper.

**Verification:** Lint did not pass, due to existing source issues outside this Phase 1 scope.

## 17. Manual Reminder Regression Findings

### Static and unit verification

- Manual Add/Edit now reaches shared validator
- Manual Add/Edit now reaches shared entity factory
- Manual save calls `saveConfirmed`
- Manual edit calls `updateConfirmed`
- Existing recurring, snooze, due-date and manual time unit suites pass
- Existing room migration test setup remains unchanged

### Not completed

- Live Add/Edit emulator UI needs follow-up due to the emulator Espresso `InputManager.getInstance` failure
- Real alarm scheduling, snooze and reboot behavior need real-device verification
- Exact alarm permission behavior needs real-device verification
- Notification and full-screen policy need real-device verification

## 18. Network Audit Result

Result:

- No internet permission
- No speech network permission
- No speech network dependency
- No HTTP client dependency
- No remote analytics SDK found
- No Firebase SDK found
- No voice API code found

**No voice data transmission was introduced in Phase 1.**

**Zero-application network transmission remains NOT VERIFIED.**

## 19. Remaining Risks

1. `ReminderIdGenerator` is process-local and should remain database-collision-safe when future concurrent saves are added.
2. Room currently uses `OnConflictStrategy.REPLACE` for insert; future voice save should use a final collision-safe ID or DAO conflict handling.
3. PendingIntent action/URI identity improvement needs real-device scheduling and cancellation testing.
4. Legacy and current PendingIntents must be tested against old alarms after app update.
5. Instrumentation suite failures include emulator permission/service limitations and Espresso compatibility.
6. Android lint still fails on existing unrelated source issues.
7. MyTick has no on-device voice engine yet.
8. The previous worktree changes in `MyTickTheme.kt` and `ThemePaletteTest.kt` were not modified by Phase 1 implementation.

## 20. Recommended Phase 2 Plan

Phase 2 should begin only after explicit approval and should cover:

1. Offline ASR proof-of-concept
2. Runtime offline recognition support check
3. Microphone permission test
4. Raw PCM capture design
5. Hindi/Hinglish/English model benchmark
6. Clear unsupported-model state
7. No network fallback
8. Unit test for recognition state and cancellation

Do not begin Phase 2 now.
