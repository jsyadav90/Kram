# MyTick Android Application – Complete Project Audit & Voice Assistant Integration Assessment

## Audit Scope

- Audit-only inspection
- No project files created, modified, deleted or renamed
- Existing worktree changes were not reverted
- Static code inspection performed
- **Not Verified:** real-device behavior and runtime build status

---

# PART 1 – Project Structure & Architecture

## 1.1 Basic Project Information

| Item | Actual Finding |
|---|---|
| Application package | `com.offline.reminder` |
| Android Gradle Plugin | `8.11.1` |
| Kotlin | `2.1.21` |
| KSP | `2.1.21-2.0.1` |
| JDK target | Java 17 |
| Compile SDK | 36 |
| Minimum SDK | 26 |
| Target SDK | 36 |
| Compose | Compose BOM `2025.06.01` |
| Room | `2.7.2` |
| WorkManager | `2.10.2` |
| Serialization | Kotlinx Serialization JSON `1.8.1` |
| Dependency Injection | Not present |
| Navigation library | Not present |

## 1.2 Architecture

The project uses a **Compose UI + ViewModel + Repository + DAO + Room** architecture.

It is partly MVVM-like, but not a strict or fully separated architecture:

- UI and navigation are concentrated in `MainActivity.kt`
- `ReminderViewModel` is defined inside `MainActivity.kt`
- Repository logic is in `ReminderRepository.kt`
- Database operations are in `ReminderDao.kt`
- Alarm and recurrence logic are separate utility classes
- No Hilt, Koin or other dependency-injection framework is used
- No dedicated UI, domain or data package separation
- No navigation controller or Navigation Compose dependency

This is not Clean Architecture, although it is organized enough to support voice integration using the existing data flow.

## 1.3 Application Entry Points

| Component | File | Purpose |
|---|---|---|
| Application class | `app/src/main/java/com/offline/reminder/ReminderApplication.kt` | Initializes cleanup and backup observers |
| Main activity | `app/src/main/java/com/offline/reminder/MainActivity.kt` | Hosts Compose UI, ViewModel and navigation |
| Alarm activity | `app/src/main/java/com/offline/reminder/AlarmActivity.kt` | Displays loud/alarm reminder UI |
| Playback service | `app/src/main/java/com/offline/reminder/AlarmPlaybackService.kt` | Plays alarm sound and controls ringing |
| Manifest | `app/src/main/AndroidManifest.xml` | Registers activities, service and receivers |

## 1.4 Project Structure

```text
app/src/main/java/com/offline/reminder/
├── MainActivity.kt
├── MyTickTheme.kt
├── ReminderApplication.kt
├── ReminderRepository.kt
├── ReminderScheduler.kt
├── ReminderReceiver.kt
├── SnoozeReceiver.kt
├── StopReceiver.kt
├── BootReceiver.kt
├── RecurrenceEngine.kt
├── ReminderSections.kt
├── SettingsComponents.kt
├── CleanupWorker.kt
├── ReminderDateDefaults.kt
├── AlarmActivity.kt
├── AlarmPlaybackService.kt
├── data/
│   ├── ReminderEntity.kt
│   ├── ReminderDao.kt
│   └── ReminderDatabase.kt
├── backup/
│   ├── BackupCrypto.kt
│   ├── BackupPreferences.kt
│   ├── BackupRestoreRepository.kt
│   ├── BackupRestoreSettings.kt
│   ├── BackupScheduler.kt
│   ├── BackupStateStore.kt
│   ├── BackupWorker.kt
│   └── LocalBackupStorage.kt
└── security/
    ├── AppLockManager.kt
    └── AppLockScreens.kt
```

## 1.5 Utility, Manager and Service Classes

| Class | File | Responsibility |
|---|---|---|
| `ReminderViewModel` | `MainActivity.kt` | Save, update, delete, complete, pause and skip operations |
| `ReminderRepository` | `ReminderRepository.kt` | Repository abstraction over DAO |
| `RecurrenceEngine` | `RecurrenceEngine.kt` | Repeat calculation and occurrence generation |
| `ReminderScheduler` | `ReminderScheduler.kt` | AlarmManager scheduling and cancellation |
| `ReminderReceiver` | `ReminderReceiver.kt` | Handles scheduled reminder delivery |
| `SnoozeReceiver` | `SnoozeReceiver.kt` | Processes snooze requests |
| `StopReceiver` | `StopReceiver.kt` | Completes or advances reminders |
| `BootReceiver` | `BootReceiver.kt` | Reschedules reminders after reboot/time changes |
| `AlarmPlaybackService` | `AlarmPlaybackService.kt` | Foreground alarm playback and active-ringing tracking |
| `AlarmActivity` | `AlarmActivity.kt` | Alarm/snooze/stop controls |
| `AppLockManager` | `security/AppLockManager.kt` | Password, PIN, pattern and device authentication |
| `ThemeManager` | `MyTickTheme.kt` | Theme and appearance state |
| `BackupCrypto` | `backup/BackupCrypto.kt` | AES-GCM backup encryption |
| `BackupRestoreRepository` | `backup/BackupRestoreRepository.kt` | Backup restore and rescheduling |
| `CleanupWorker` | `CleanupWorker.kt` | Deletes old completed reminders |

---

# PART 2 – Existing Application Features

| Feature | Status | Actual File Path | Verification |
|---|---|---|---|
| Home Dashboard | Implemented | `MainActivity.kt`, `ReminderSections.kt` | Displays grouped reminders, overdue, snoozed, missed, paused and upcoming sections |
| Calendar | Implemented | `MainActivity.kt` | Month navigation, date selection, occurrence markers and selected-date reminders |
| Add Reminder | Implemented | `MainActivity.kt` (`AddEditReminderDialog`) | Complete manual form with validation and save |
| Edit Reminder | Implemented | `MainActivity.kt` | Uses the same dialog and repository/update flow as Add |
| Reminder Details | Implemented | `MainActivity.kt` (`ReminderDetailsDialog`) | Shows schedule, due date, priority, type and repeat information |
| Search | Implemented | `MainActivity.kt` (`HomeSearchBar`, `HomeScreen`) | Searches title and description |
| Filter | Implemented | `MainActivity.kt` (`filterReminders`) | All, Today, Upcoming, Snoozed, Missed, Overdue, Paused, Recurring, priority and Completed |
| Settings menu | Implemented | `MainActivity.kt` (`SettingsMenuScreen`) | Provides all settings categories |
| General Settings | Implemented | `MainActivity.kt` (`GeneralSettingsScreen`) | Theme, dark mode, 24-hour time, date format, week start and default type |
| Snooze Settings | Implemented | `MainActivity.kt` (`SnoozeSettingsScreen`) | Duration and maximum snooze count |
| Alarm & Sound | Implemented | `MainActivity.kt` (`AlarmSoundSettingsScreen`) | Ring duration, default sound/vibration, ringtone, volume and system access |
| Notification Settings | Implemented | `MainActivity.kt` (`NotificationSettingsScreen`) | Enable, sound, vibration and tap behavior |
| Data & Storage | Implemented | `backup/BackupRestoreSettings.kt`, `BackupWorker.kt` | Encrypted local backup, restore, scheduling and cleanup |
| Security & Privacy | Implemented | `MainActivity.kt`, `security/AppLockManager.kt` | App Lock and privacy information |
| App Lock | Implemented | `security/AppLockManager.kt`, `security/AppLockScreens.kt` | Password, PIN, pattern and Android device credential |
| About | Implemented | `MainActivity.kt` (`AboutSettingsScreen`) | Version, privacy, terms and support placeholders/actions |
| Voice Assistant | Missing | Not present | No microphone UI or voice recognition implementation |

---

# PART 3 – Database & Reminder Management

## 3.1 Database Components

| Component | File |
|---|---|
| Database class | `app/src/main/java/com/offline/reminder/data/ReminderDatabase.kt` |
| Reminder entity | `app/src/main/java/com/offline/reminder/data/ReminderEntity.kt` |
| Reminder DAO | `app/src/main/java/com/offline/reminder/data/ReminderDao.kt` |
| Repository | `app/src/main/java/com/offline/reminder/ReminderRepository.kt` |
| Database name | `offline_reminders.db` |
| Database version | `5` |
| Relationships | None; only one entity |
| Type converters | None |
| Schema export | Enabled under `app/schemas/com.offline.reminder.data.ReminderDatabase/` |

## 3.2 Reminder Entity Fields

| Field | Data Type | Nullable | Default | Purpose |
|---|---|---:|---|---|
| `id` | Long | No | Generated at UI save | Primary key |
| `title` | String | No | `""` at UI level | Reminder title |
| `description` | String | No | `""` | Optional description |
| `scheduledAt` | Long | No | Required | Epoch milliseconds for next/current reminder |
| `timezone` | String | No | System timezone ID | Timezone used for recurrence |
| `dueAt` | Long | Yes | `null` | Optional separate due date/time |
| `alarmType` | String | No | `NOTIFICATION` or `LOUD_ALARM` | Reminder delivery type |
| `notificationEnabled` | Boolean | No | `true` | Whether notifications are enabled |
| `soundEnabled` | Boolean | No | `true` | Reminder-level sound |
| `vibrationEnabled` | Boolean | No | `true` | Reminder-level vibration |
| `ringtoneUri` | String | Yes | `null` | Selected alarm ringtone |
| `priority` | String | No | `DEFAULT` | `HIGH`, `DEFAULT`, or `LOW` |
| `recurrenceType` | String | No | `NONE` | Daily, weekly, monthly, yearly or custom |
| `interval` | Int | No | `1` | Repeat interval |
| `weekdays` | String | No | `""` | Comma-separated weekdays |
| `skippedOccurrenceDates` | String | No | `""` | Skipped recurrence dates |
| `monthlyDay` | Int | No | `1` | Monthly repeat day |
| `monthlyDaySet` | Boolean | No | `false` | Fixed monthly day used |
| `yearlyMonth` | Int | No | `1` | Yearly repeat month |
| `yearlyDay` | Int | No | `1` | Yearly repeat day |
| `yearlyDateSet` | Boolean | No | `false` | Fixed yearly date used |
| `repeatUntil` | Long | Yes | `null` | Repeat end timestamp |
| `maxOccurrences` | Int | Yes | `null` | Maximum occurrence limit |
| `occurrenceCount` | Int | No | `0` | Number of occurrence advances |
| `snoozeMinutes` | Int | No | `10` | Duration used by one snooze |
| `snoozedUntil` | Long | Yes | `null` | Current snooze target |
| `snoozeCount` | Int | No | `0` | Snoozes for current occurrence |
| `active` | Boolean | No | `true` | Whether reminder is active |
| `completed` | Boolean | No | `false` | Whether reminder is completed |
| `completedAt` | Long | Yes | `null` | Completion timestamp |
| `completedOccurrenceCount` | Int | No | `0` | Count of completed occurrences |
| `dismissed` | Boolean | No | `false` | Stored but not heavily used |
| `createdAt` | Long | No | Current epoch time | Creation time |
| `updatedAt` | Long | No | Current epoch time | Last update time |

## 3.3 DAO Operations

The DAO supports:

- Observe all reminders
- Get reminder by ID
- Get active reminders
- Get database snapshot
- Insert
- Insert-all
- Replace-all
- Update
- Delete
- Search
- Set completed
- Complete occurrence
- Set active
- Snooze
- Delete old completed reminders
- Delete all reminders

## 3.4 Data Flow

```text
Compose UI
  -> AddEditReminderDialog creates ReminderEntity
  -> ReminderViewModel.save/update
  -> ReminderRepository
  -> ReminderDao
  -> ReminderDatabase / offline_reminders.db
  -> Flow<List<ReminderEntity>>
  -> Compose UI recomposes
```

Editing uses the same entity, repository and DAO.

## 3.5 Missing or Incomplete Database Parts

- No source field indicating manual, voice or imported reminder
- No transcript field
- No parser-confidence field
- No AI-provider metadata
- No unique database constraint for duplicate reminders
- `dismissed` exists but has limited practical use
- `maxOccurrences` is stored but UI currently does not fully expose or manage it
- No dedicated ViewModel package or state-management layer
- No Room type converters are needed for current primitive fields

A database migration is not required for a basic voice assistant.

---

# PART 4 – Alarm & Notification System

## 4.1 Existing Alarm Components

| Component | File | Implementation |
|---|---|---|
| AlarmManager | `ReminderScheduler.kt` | `setAlarmClock` |
| Broadcast alarm | `ReminderScheduler.kt`, `ReminderReceiver.kt` | `PendingIntent.getBroadcast` |
| Full-screen intent | `ReminderScheduler.kt`, `AlarmActivity.kt` | `AlarmActivity` PendingIntent |
| Notification channel | `ReminderReceiver.kt`, `AlarmPlaybackService.kt` | Dynamic reminder channels |
| Exact alarm permission | `ReminderScheduler.kt` | Android 12+ `canScheduleExactAlarms` |
| Full-screen access | `AlarmActivity.kt`, `MainActivity.kt` | Special settings screen |
| Boot recovery | `BootReceiver.kt` | Reschedules active future reminders |
| Time/timezone broadcast | `BootReceiver.kt` | Receives timezone/time changes |
| Snooze | `SnoozeReceiver.kt` | Updates DB and reschedules |
| Stop | `StopReceiver.kt`, `AlarmActivity.kt` | Completes or advances recurring reminder |
| Recurrence | `RecurrenceEngine.kt` | Daily, weekly, monthly, yearly and custom |
| Foreground service | `AlarmPlaybackService.kt` | Loud alarm playback |

## 4.2 Creation to Alarm Flow

```text
Add/Edit screen
  -> Build ReminderEntity
  -> ReminderViewModel.save/update
  -> ReminderRepository
  -> ReminderDao.insert/update
  -> ReminderScheduler.ensureExactAlarmPermission
  -> ReminderScheduler.schedule
  -> AlarmManager setAlarmClock
  -> ReminderReceiver receives trigger
  -> Reload ReminderEntity from Room
  -> Validate active/completed/repeat state
  -> Create notification channel
  -> Display notification or start AlarmPlaybackService
  -> Open AlarmActivity/full-screen screen
  -> Snooze or Stop
  -> Update Room and reschedule next occurrence
```

## 4.3 Reuse for Voice Assistant

The existing alarm system can be reused directly. Voice reminders should create a normal `ReminderEntity`, call `ReminderViewModel.save`, and let `ReminderViewModel` call `ReminderRepository.save` and `ReminderScheduler.schedule`.

No second alarm system is needed.

## 4.4 Confirmed Alarm Risks

- PendingIntent request codes use `id.toInt()`; reminder IDs outside Int range may collide
- `USE_EXACT_ALARM` and `SCHEDULE_EXACT_ALARM` both appear in the manifest
- Exact alarm permission can be revoked after app installation
- Full-screen alarm behavior depends on Android policy and OEM settings
- Alarm sound and ringing behavior vary across OEM implementations
- Boot rescheduling only reschedules reminders whose trigger remains in the future
- DST recurrence behavior needs real-device validation
- Notification channel settings can be changed outside the app

---

# PART 5 – Existing Add Reminder Workflow

## 5.1 Add/Edit Fields

| Field | Status |
|---|---|
| Title | Implemented, required, 120-character limit |
| Description | Implemented, optional, 4000-character limit |
| Reminder date | Implemented |
| Reminder time | Implemented, 12/24-hour UI |
| Due date | Optional and implemented |
| Reminder type | Alarm or Notification |
| Priority | High, Medium/Default or Low |
| Repeat | None, daily, weekly, monthly, yearly or custom |
| Custom interval | 1–365 |
| Weekday selection | Implemented for weekly/custom-weekly |
| Repeat end | Implemented |
| Sound | Implemented for loud alarms |
| Vibration | Implemented |
| Ringtone | Implemented using system ringtone picker |
| Snooze | Uses global snooze settings |

## 5.2 Validation

Add/Edit validates:

- Title is not blank
- Scheduled time is in the future
- Due date/time is not earlier than reminder schedule
- Custom repeat interval is valid
- Weekly repeats have selected weekdays
- Repeat end is not before first occurrence
- Duplicate title and schedule in the same active reminder minute
- Title and description trimming
- ID and timestamps
- Repeat configuration

## 5.3 Save Flow

1. Build an entity
2. Check required title
3. Check repeat and interval settings
4. Check future schedule
5. Check due date
6. Check duplicate title/time
7. Generate ID
8. Copy existing recurrence metadata for edit
9. Call `onSave(ReminderEntity)`
10. ViewModel either saves or updates
11. Repository writes to Room
12. Scheduler cancels old alarm on edit
13. Scheduler schedules the new alarm
14. Compose UI closes the editor

## 5.4 Edit Reuse

Edit currently uses:

- The same `AddEditReminderDialog`
- The same validation logic
- The same `ReminderEntity`
- The same repository
- The same DAO
- The same alarm scheduler
- The same state flow to Home and Calendar

This makes it suitable for voice preview editing.

---

# PART 6 – Settings & User Preferences

Most settings are stored in SharedPreferences.

DataStore is not used.

## 6.1 General Preferences

| Setting | Storage Key | Default | Used by Voice |
|---|---|---|---|
| Appearance | ThemeManager preferences | System/light compatible behavior | No |
| Dark theme | `dark` | Device/system behavior | No |
| Theme ID | ThemeManager preference | `ocean_blue` | No |
| 24-hour time | `24h` | `false` | Preview formatting |
| Date format | `date_pattern` | `MMM d, yyyy` | Preview formatting |
| Start of week | `start_of_week` | Sunday | Calendar/week resolution |
| Default alarm type | `default_alarm_type` | `LOUD_ALARM` | Yes |
| Default priority | Not available | `DEFAULT` | Yes |
| Default snooze | `snooze` | 10 minutes | Yes |
| Snooze unit | `snooze_unit` | Minutes | Yes |
| Maximum snoozes | `snooze_limit` | 5 | Yes |
| Alarm volume | `alarm_volume` | 100 | No |
| Default sound | `default_sound` | `true` | Yes |
| Default ringtone | `default_ringtone_uri` | System default | Yes |
| Default vibration | `vibration` | `true` | Yes |
| Notification enabled | `notifications_enabled` | `true` | Yes |
| Notification sound | `notification_sound` | `true` | Yes |
| Notification vibration | `notification_vibration` | `true` | Yes |
| Notification behavior | `notification_behavior` | Alarm screen | No |
| Alarm ring duration | `alarm_ring_minutes` | 5 | No |
| Cleanup duration | `cleanup_value`, `cleanup_unit` | 30 days | No |

## 6.2 Voice Default Behavior

For fields not specified by the user:

- Priority → `DEFAULT`
- Alarm type → `default_alarm_type`
- Sound → `default_sound`
- Ringtone → `default_ringtone_uri`
- Vibration → `vibration`
- Snooze duration → `snooze`
- Notifications → `notifications_enabled`
- Timezone → `ZoneId.systemDefault()`
- Title → Clarification or extracted imperative action
- Schedule → Ask clarification if missing or ambiguous

---

# PART 7 – Voice Assistant Integration Assessment

## 7.1 Integration Feasibility

A voice assistant is feasible, but requires new implementation in:

- Microphone UI
- Runtime permission handling
- Speech recognition
- NLP/intent extraction
- Relative date/time resolution
- Clarification workflow
- Reminder preview
- Voice-specific state
- Optional secure backend for AI parsing
- Hindi/Hinglish/English test coverage

The existing Room database and reminder workflow can be reused without duplication.

## 7.2 Correct Integration Model

```text
Microphone UI
  -> SpeechRecognizer
  -> Transcript
  -> NLP/parser boundary
  -> ParsedReminder DTO
  -> Validation and clarification
  -> Voice Preview
  -> User confirms/edits
  -> Convert DTO to existing ReminderEntity
  -> ReminderViewModel.save/update
  -> ReminderRepository
  -> ReminderDao
  -> Room
  -> ReminderScheduler
```

Manual Add Reminder and Voice Assistant should use:

- Same `ReminderEntity`
- Same repository
- Same DAO
- Same ViewModel save/update operations
- Same validation helpers
- Same duplicate detection
- Same alarm scheduler
- Same Home and Calendar state flow

## 7.3 What Should Be Reused

- `ReminderEntity`
- `ReminderDao`
- `ReminderRepository`
- `ReminderViewModel.save/update`
- `AddEditReminderDialog`
- `ReminderScheduler`
- `ReminderReceiver`
- `RecurrenceEngine`
- Shared preferences defaults
- Existing validation rules
- Existing Home and Calendar screens

## 7.4 Where the Existing Editor May Need Modification

The editor currently owns entity construction and validation internally.

For voice integration, the cleanest modification is to extract:

- ID generation
- Duplicate validation
- Future-time validation
- Entity construction
- Repeat validation
- Due-date validation
- Save scheduling

into reusable ViewModel/repository helpers or a shared reminder validation service.

This avoids duplicating validation in the voice parser.

---

# PART 8 – AI & Speech Recognition Readiness

| Capability | Current Status |
|---|---|
| `SpeechRecognizer` | Missing |
| `RecognizerIntent` | Missing |
| Android speech-to-text | Missing |
| `RECORD_AUDIO` | Missing |
| AI API integration | Missing |
| HTTP client | Missing |
| Retrofit | Missing |
| OkHttp | Missing |
| Ktor | Missing |
| JSON serialization | Present via Kotlinx Serialization |
| Internet permission | Missing |
| API key configuration | Missing |
| NLP library | Missing |
| Java/Kotlin date parser | Available via `java.time`, but no natural-language parser |
| Locale handling | Partial |

## 8.1 Native Android Speech Recognition

Suitable for a first implementation.

Requirements:

- Add `RECORD_AUDIO`
- Add runtime microphone permission
- Add `SpeechRecognizer`
- Add `RecognizerIntent`
- Handle unavailable recognition service
- Handle language and offline availability
- Launch recognition only after microphone tap
- Stop recognition on cancellation or app lock

Limitations:

- Availability depends on device/Android implementation
- Hindi/Hinglish quality varies
- Results are not guaranteed offline
- Ambient noise affects results
- Native speech recognition does not understand intent or relative dates

## 8.2 Online AI Intent Extraction

This provides stronger Hindi/Hinglish/English understanding.

Required additions:

- Secure backend proxy
- Network permission
- HTTP client
- JSON serialization
- Request/response DTOs
- Timeout and retry handling
- Structured JSON output
- Confidence and ambiguity fields
- Server-side token limits
- Audit/logging policy

The Android app should not contain a private AI API key.

## 8.3 Offline/Device NLP

Possible as a fallback:

- Android native recognizer
- Local rules for common date/time phrases
- Local parser for Hindi/Hinglish/English
- Confirmation for ambiguous values
- Smaller model or ML runtime, if justified

## 8.4 Security Considerations

- Never store provider API keys in APK resources or Gradle properties
- Use an authenticated backend, proxy or gateway
- Do not send microphone audio unnecessarily
- Disclose when transcripts are uploaded
- Redact voice transcripts from logs
- Set network and backend timeouts
- Validate AI output before constructing reminders
- Reject impossible or past dates
- Require preview confirmation for ambiguous values
- Use TLS
- Allow the user to cancel before saving
- Do not save any reminder until confirmation

---

# PART 9 – Permissions & Android Compatibility

| Permission | Manifest | Runtime | Special Access | Current Status |
|---|---|---|---|---|
| `POST_NOTIFICATIONS` | Declared | Required on Android 13+ | No | Requested in `MainActivity.onCreate` |
| `SCHEDULE_EXACT_ALARM` | Declared | Android 12+ access check | Android special app access | UI and `ReminderScheduler` handle settings |
| `USE_EXACT_ALARM` | Declared | Platform policy/special usage | May depend on app category | Declared |
| `RECEIVE_BOOT_COMPLETED` | Declared | No | No | `BootReceiver` reschedules active reminders |
| `USE_FULL_SCREEN_INTENT` | Declared | No general runtime permission | Android full-screen settings may be restricted | Checked and linked from settings |
| `RECORD_AUDIO` | Not declared | Required | No special settings | Missing |
| `INTERNET` | Not declared | No | No | Missing |
| `VIBRATE` | Declared | No | No | Used for alarms |
| `WAKE_LOCK` | Declared | No | No | Used in alarm wake behavior |
| `FOREGROUND_SERVICE` | Declared | No | No | Used for alarm playback |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Declared | No | Android foreground-service policy | Declared |
| `USE_BIOMETRIC` | Declared | System API prompt | Device credential settings | Used for App Lock |

## Compatibility Concerns

- Android 12+ exact-alarm access is device-policy dependent
- Android 13+ notification permission is runtime
- Android 14+ foreground-service timing and launch restrictions may affect alarms
- Full-screen intent restrictions vary by Android version and OEM
- Speech recognizer availability and locale support vary by device
- OEM battery optimization can delay or affect alarms
- OEMs may restrict foreground alarm or background activity
- Native voice recognition may require Google services or network access

---

# PART 10 – Missing Components & Technical Risks

## 10.1 Missing Voice Components

- Microphone button
- Microphone permission request
- `SpeechRecognizer` implementation
- Recognition lifecycle cancellation
- Hindi/Hinglish/English locale selection
- Partial transcript UI
- Intent parser
- Structured parsed-reminder DTO
- Relative-date resolver
- Ambiguity/confidence handling
- Clarification dialog
- Reminder preview
- Voice preview edit/cancel controls
- AI/API backend or local NLP fallback
- Internet permission and HTTP dependency
- Voice source metadata
- Voice-specific tests

## 10.2 Confirmed Technical Risks

- `MainActivity.kt` is extremely large
- No DI or service container
- UI validation and entity construction are tightly coupled
- ID generation uses epoch-milliseconds plus a random suffix
- PendingIntent request codes may collide due to Int conversion
- Timezone and DST behavior may need hardening
- Voice transcript/AI privacy policy is absent
- No real-device test evidence
- Exact alarm and full-screen access can change outside the app

## 10.3 Potential Risks

- Hinglish date/time parsing ambiguity
- “Kal”, “parso”, “agle Monday” interpretation depends on locale/timezone
- “1 baje” could mean 1 AM or 1 PM
- Relative dates can cross DST or month/year boundaries
- Multiple reminders in one transcript may require a multi-command parser
- Recurring and “until” commands may require user clarification
- Voice recognition providers may return mixed Hindi and English
- API latency may interrupt or confuse confirmation UX
- AI misinterpretation could create wrong reminders

## 10.4 Testing That Needs a Real Device

- Microphone permission behavior
- SpeechRecognizer languages and offline availability
- OEM alarm delivery
- Exact alarm permission
- Full-screen alarm activity
- Alarm service playback
- Notification tapping
- Reboot recovery
- Timezone/DST changes
- App Lock voice preview privacy
- Android 12–14 exact alarms
- Android 13+ notification permissions
- Background process termination

---

# PART 11 – Recommended Implementation Plan

## Phase 1 – Existing Architecture Preparation

**Reuse:**
- `ReminderEntity`
- `ReminderDao`
- `ReminderDatabase`
- `ReminderRepository`
- `ReminderViewModel`
- `ReminderScheduler`
- `RecurrenceEngine`
- `AddEditReminderDialog`

**New files:**
- `voice/VoiceReminderParser.kt`
- `voice/ParsedReminder.kt`
- `voice/ReminderDraftResolver.kt`
- `voice/VoiceReminderPreview.kt`
- `voice/SpeechRecognitionManager.kt`
- `voice/VoiceReminderValidator.kt`

**Sequence:**
1. Extract entity construction from `AddEditReminderDialog`
2. Add shared validation functions
3. Add shared `ReminderViewModel.saveConfirmedReminder`
4. Improve ID generation
5. Centralize PendingIntent request-code generation
6. Add voice preview without modifying Room

**Risk:** Do not add a second repository or alarm system.

## Phase 2 – Voice Input

**Modify:**
- `AndroidManifest.xml`
- `MainActivity.kt`

**Add:**
- Speech recognition manager
- Microphone UI
- Runtime permission flow
- Transcript UI

**Sequence:**
1. Add a microphone button
2. Declare `RECORD_AUDIO`
3. Request permission
4. Initialize `SpeechRecognizer`
5. Use `RecognizerIntent`
6. Display partial and final transcript
7. Stop/cancel recognition safely
8. Handle unavailable recognition
9. Route transcript to parser

**Risks:** Permanent permission denial, unavailable recognizer, microphone cancellation and OEM variations.

## Phase 3 – AI Understanding

**Reuse:**
- `RecurrenceEngine`
- `ZoneId`
- Shared preferences
- Existing `ReminderEntity`

**New components:**
- Parser request/response DTO
- Intent extraction service
- Date/time resolver
- Locale resolver
- Ambiguity detection
- Clarification state
- Optional backend proxy

**Recommended parser output:**
- Title
- Description
- Date/time
- Timezone
- Priority
- Alarm type
- Repeat type
- Interval
- Weekdays
- Repeat end
- Due date
- Sound/vibration
- Confidence
- Missing fields
- Ambiguities

**Risks:** Hallucination, 12/24-hour ambiguity, DST, mixed scripts and multiple reminders.

## Phase 4 – Reminder Preview

**Modify:**
- `MainActivity.kt`
- Add/edit dialog or extracted editor

**Add:**
- `VoiceReminderPreview.kt`

**Sequence:**
1. Show extracted title and description
2. Show final date/time and timezone
3. Show priority/type/repeat/sound/vibration
4. Allow edit
5. Allow cancel
6. Reuse existing editor for corrections
7. Require explicit confirmation
8. Do not save during recognition or parsing

**Risk:** Voice preview must respect App Lock privacy.

## Phase 5 – Existing Database Integration

**Modify:**
- `ReminderViewModel`
- Shared entity construction and validation
- `MainActivity.kt`

**Sequence:**
1. Convert confirmed parser draft to `ReminderEntity`
2. Apply existing defaults
3. Apply existing duplicate check
4. Call `ReminderViewModel.save`
5. Repository inserts entity
6. DAO writes Room
7. Observe Room and refresh Home/Calendar

**No database migration is required.**

## Phase 6 – Existing Alarm Integration

**Reuse:**
- `ReminderScheduler`
- `ReminderReceiver`
- `RecurrenceEngine`
- `SnoozeReceiver`
- `StopReceiver`
- `BootReceiver`
- `AlarmPlaybackService`
- `AlarmActivity`

**Sequence:**
1. After save, call existing ViewModel scheduling path
2. Respect exact alarm permission
3. Schedule repeat alarms
4. Reuse snooze and stop receivers
5. Keep reboot/time-change recovery
6. Verify scheduled alarm after save
7. Test update and cancellation

**Risks:** Exact alarm denial, PendingIntent collision, DST and OEM restrictions.

## Phase 7 – Testing & Final Integration

Minimum test matrix:

- Hindi, Hinglish and English commands
- “kal”
- “parso”
- “30 minute baad”
- “agle Monday”
- “next month”
- “tomorrow at 5 PM”
- Monday/weekday recurrence
- Monthly and yearly recurrence
- Missing title/date/time
- Ambiguous AM/PM
- Duplicate title/time
- Past date
- Edit after preview
- Cancel before saving
- App restart
- Room restore
- Device reboot
- Exact alarm permission denial
- Notification permission denial
- App Lock enabled
- Manual and voice reminders together
- DST and timezone changes
- Real-device alarm playback

---

# PART 12 – Final Assessment

## A. Current Application Status

**Already working:**
- Local Room reminder database
- Compose Home and Calendar
- Add/edit reminder workflow
- Search and filter
- Recurrence engine
- AlarmManager scheduling
- Notifications and foreground alarm playback
- Snooze, stop and completion
- Boot/time-change rescheduling
- Exact alarm and full-screen settings UI
- SharedPreferences settings
- Backup, restore and encrypted local storage
- App Lock
- Data cleanup
- Home pinned shortcut
- Unit and Android instrumentation test files

**Incomplete or missing:**
- Voice/speech recognition
- AI/NLP parser
- Microphone permission
- Voice preview
- Voice clarification workflow
- Internet/API infrastructure
- Source metadata for voice-created reminders
- Centralized reminder validation outside the UI
- Full real-device verification

## B. Voice Assistant Feasibility

- **Directly reusable:** Database, repository, scheduler, recurrence, Home and Calendar
- **Requires modification:** MainActivity, ViewModel, validation and editor architecture
- **Requires new implementation:** Speech recognition, parser, clarification, preview and AI boundary
- **Not currently possible without further work:** Voice functionality is absent

## C. Existing Components to Reuse

- `ReminderEntity` – `app/src/main/java/com/offline/reminder/data/ReminderEntity.kt`
- `ReminderDao` – `app/src/main/java/com/offline/reminder/data/ReminderDao.kt`
- `ReminderDatabase` – `app/src/main/java/com/offline/reminder/data/ReminderDatabase.kt`
- `ReminderRepository` – `app/src/main/java/com/offline/reminder/ReminderRepository.kt`
- `ReminderViewModel` – `app/src/main/java/com/offline/reminder/MainActivity.kt`
- `AddEditReminderDialog` – `app/src/main/java/com/offline/reminder/MainActivity.kt`
- `ReminderScheduler` – `app/src/main/java/com/offline/reminder/ReminderScheduler.kt`
- `ReminderReceiver` – `app/src/main/java/com/offline/reminder/ReminderReceiver.kt`
- `RecurrenceEngine` – `app/src/main/java/com/offline/reminder/RecurrenceEngine.kt`
- `SnoozeReceiver` – `app/src/main/java/com/offline/reminder/SnoozeReceiver.kt`
- `StopReceiver` – `app/src/main/java/com/offline/reminder/StopReceiver.kt`
- `BootReceiver` – `app/src/main/java/com/offline/reminder/BootReceiver.kt`
- `AlarmPlaybackService` – `app/src/main/java/com/offline/reminder/AlarmPlaybackService.kt`
- `AlarmActivity` – `app/src/main/java/com/offline/reminder/AlarmActivity.kt`
- `AppPreferencesState` – `app/src/main/java/com/offline/reminder/MainActivity.kt`
- `ThemeManager` – `app/src/main/java/com/offline/reminder/MyTickTheme.kt`
- `AppLockManager` – `app/src/main/java/com/offline/reminder/security/AppLockManager.kt`

## D. New Components Required

Minimum for native speech plus local parser:

- Voice UI and state
- `RECORD_AUDIO` permission handling
- Speech recognizer manager
- Parsed reminder model
- Relative date/time resolver
- Ambiguity and clarification state
- Voice reminder preview
- Shared validation/extraction helper
- Speech/parser tests

Additional for online AI:

- Backend AI proxy
- Network permission
- HTTP client
- API DTOs
- Secure authentication
- Timeout/retry policy
- AI response validation
- Privacy and logging controls

## E. Database Changes Required

No database schema change is required for the basic voice assistant.

The existing `ReminderEntity` already contains enough fields for:

- Title
- Description
- Scheduled time
- Due date
- Priority
- Alarm type
- Repeat settings
- Snooze
- Sound
- Vibration
- Ringtone
- Active/completed state
- Timestamps

Optional source/transcript/confidence fields would require a later migration.

## F. Alarm System Changes Required

No replacement alarm system is required.

Recommended improvements:

- Improve PendingIntent request-code uniqueness
- Keep exact-alarm permission handling centralized
- Improve DST/timezone recovery
- Expose scheduler/validation methods for voice-confirmed reminders
- Preserve existing repeat, snooze, reboot and notification behavior
- Add test hooks for scheduling and recurring occurrence planning

## G. Implementation Roadmap

1. Extract shared reminder validation and entity construction
2. Implement microphone permission and native speech recognition
3. Add initial local or online parser
4. Implement relative date/time resolution
5. Implement ambiguity and clarification flow
6. Build voice preview and edit/cancel controls
7. Convert confirmed draft to `ReminderEntity`
8. Reuse `ReminderViewModel`, Room and `ReminderRepository`
9. Reuse `ReminderScheduler`
10. Test manual and voice-created reminders together
11. Test real-device speech and alarm behavior
12. Add optional source metadata only if required

## H. Important Questions

1. Should voice parsing be online AI-based or completely on-device?
2. If online AI is approved, should Android call a backend or should a provider SDK be used?
3. Which Hindi, Hinglish and English locales must be supported?
4. Should “1 PM”/“1 bajay”/“1 baje” default to afternoon or ask clarification?
5. Should the voice assistant support only one reminder or multiple reminders?
6. Should title and description be fully automatic or should title clarification always be required?
7. Should AI transcripts be stored, sent to analytics or deleted immediately?
8. Is App Lock required to show the voice preview and transcript?
9. Is a voice-created reminder source label required?
10. Should snooze, sound and vibration defaults come from settings or require confirmation?

---

# PHASE 0 – Offline Voice Assistant Implementation Readiness Report

## Phase 0 Status

Inspection complete. No source code or manifest changes have been made. Implementation should not start until this report is approved.

## A. Exact Existing Classes and Functions to Reuse

### Reminder creation and editing

| Existing Component | Exact File / Function | Reuse |
|---|---|---|
| Reminder entity | `app/src/main/java/com/offline/reminder/data/ReminderEntity.kt` | Use as the only reminder entity |
| Reminder DAO | `app/src/main/java/com/offline/reminder/data/ReminderDao.kt` | Use all reminder CRUD operations |
| Reminder database | `app/src/main/java/com/offline/reminder/data/ReminderDatabase.kt` | Keep database name and add migration only for voice metadata |
| Repository | `app/src/main/java/com/offline/reminder/ReminderRepository.kt` | Use for insert/update/delete/complete/pause |
| ViewModel | `ReminderViewModel` in `MainActivity.kt` | Use `save`, `update`, `delete`, `pause`, `complete` and skip flows |
| Manual editor | `AddEditReminderDialog` in `MainActivity.kt` | Reuse and extract validation/entity construction |
| Duplicate check | `AddEditReminderDialog` save block in `MainActivity.kt` | Extract into shared duplicate validator |
| ID generation | Save block in `AddEditReminderDialog` | Extract into shared ID generator |
| Default settings | `reminder_settings` SharedPreferences | Reuse alarm type, sound, vibration, ringtone and snooze defaults |

### Alarm and notification integration

| Existing Component | Exact File / Function | Reuse |
|---|---|---|
| Scheduler | `ReminderScheduler.kt` | `ensureExactAlarmPermission`, `schedule`, `cancel` |
| Scheduled receiver | `ReminderReceiver.kt` | Keep as the single alarm trigger receiver |
| Repeat logic | `RecurrenceEngine.kt` | Keep for daily, weekly, monthly, yearly and custom recurrence |
| Snooze | `SnoozeReceiver.kt` | Keep existing snooze database and rescheduling flow |
| Stop | `StopReceiver.kt` | Keep existing completion/recurrence flow |
| Reboot/time recovery | `BootReceiver.kt` | Reschedule active future reminders |
| Alarm playback | `AlarmPlaybackService.kt` | Keep foreground alarm and ringing behavior |
| Alarm UI | `AlarmActivity.kt` | Keep alarm, snooze and stop UI |

### Navigation and theme

| Existing Component | File | Reuse |
|---|---|---|
| App navigation state | `AppContent` in `MainActivity.kt` | Add voice destination or voice dialog to the existing Compose state |
| Theme manager | `MyTickTheme.kt`, `ThemeManager` | Use existing theme registry and semantic palette |
| Settings navigation | `SettingsScreen` and `settingsCategory` in `MainActivity.kt` | Add Voice Data settings category |
| App Lock | `AppLockManager`, `AppLockSession`, `AppLockScreens.kt` | Protect voice history and transcripts |

## B. Exact Files to Modify

### Phase 1 and UI

1. `app/src/main/java/com/offline/reminder/MainActivity.kt`
   - Add voice navigation entry state
   - Add voice permission handling
   - Add voice preview state
   - Add shared save-confirmation logic
   - Extract manual and voice entity construction

2. `app/src/main/java/com/offline/reminder/ReminderRepository.kt`
   - Add any small confirmed-save helper only if technically required
   - Do not create a duplicate repository

3. `app/src/main/java/com/offline/reminder/data/ReminderDatabase.kt`
   - Add migration 5 → 6 only if separate voice metadata is approved

4. `app/src/main/java/com/offline/reminder/ReminderScheduler.kt`
   - Centralize PendingIntent request code generation
   - Preserve existing alarm behavior

5. `app/src/main/AndroidManifest.xml`
   - Add `RECORD_AUDIO`
   - Add a foreground microphone service declaration only if real-time capture is moved to a service

6. `app/build.gradle.kts`
   - Add selected offline ASR dependency
   - Add any selected model packaging dependency
   - Add test dependencies only if missing

### Privacy and settings

7. `ReminderApplication.kt`
   - Schedule voice retention cleanup

8. `CleanupWorker.kt`
   - Optionally extend or add a separate voice cleanup worker

9. `MainActivity.kt`
   - Add voice data management section to Settings

10. `BackupPreferences.kt`
    - Do not include voice data settings or metadata unless explicitly designed

11. Existing backup payload code
    - Explicitly exclude voice recordings and transcript metadata from normal reminders backup

## C. New Files Required

The following are genuinely required if the full specification is implemented:

```text
app/src/main/java/com/offline/reminder/voice/
├── VoiceAssistantState.kt
├── SpeechRecognitionManager.kt
├── OfflineSpeechEngine.kt
├── MicrophoneRecorder.kt
├── VoiceCaptureCrypto.kt
├── VoiceCaptureEntity.kt
├── VoiceCaptureDao.kt
├── VoiceCaptureRepository.kt
├── VoiceCaptureStore.kt
├── VoiceRetentionWorker.kt
├── ParsedReminder.kt
├── ReminderDraft.kt
├── DateTimeResolver.kt
├── ReminderIntentParser.kt
├── ClarificationStateMachine.kt
└── VoiceReminderPreview.kt
```

Recommended supporting test files:

```text
app/src/test/java/com/offline/reminder/voice/
├── DateTimeResolverTest.kt
├── ReminderIntentParserTest.kt
├── ClarificationStateMachineTest.kt
└── VoiceCaptureCryptoTest.kt

app/src/androidTest/java/com/offline/reminder/voice/
├── VoiceReminderUiTest.kt
├── VoiceDatabaseMigrationTest.kt
└── VoiceCapturePrivacyTest.kt
```

## D. Offline Speech Engine Recommendation

### Recommendation

Use a **bundled offline ASR engine** for the production fallback instead of relying only on `SpeechRecognizer`.

Recommended first implementation candidate:

- **Sherpa-ONNX** for Android
- Streaming microphone input from `AudioRecord`
- English/Hindi/multilingual model selected after real benchmark
- Apache-2.0 runtime library
- ARM64 compatibility, matching the existing `arm64-v8a` build split

### Why this is recommended

The project is ARM64-only and Android 8+.
Sherpa-ONNX supports on-device speech recognition and offline Android integration.
It can consume raw PCM microphone data, which allows the same audio stream to be used for recognition and the encrypted recording.

However, a suitable multilingual/Hinglish model has not yet been verified from the actual device tests.
No model should be accepted until Hindi and mixed-language command tests pass.

### Android native `SpeechRecognizer`

Android provides `SpeechRecognizer`, `RecognizerIntent.EXTRA_PREFER_OFFLINE` and runtime recognition support APIs.

It is suitable for an initial POC because it requires no third-party ASR dependency.

Its limitations:

- Android documentation warns that recognition implementations may stream to remote servers
- Offline availability varies by recognizer, OEM and downloaded language model
- `EXTRA_PREFER_OFFLINE` requests offline recognition but is not a guarantee
- Hindi/Hinglish behavior requires real-device testing
- It does not provide a reliable raw PCM capture stream for simultaneous audio saving

**Decision:** Use Android native recognition only as an optional POC or compatibility path after runtime support is proven. Do not make it the sole guarantee of offline operation.

### Bundled engine comparison

| Option | Offline guarantee | Hindi/Hinglish | Model size | Runtime risk | Recommendation |
|---|---|---|---|---|---|
| Android `SpeechRecognizer` | Device/model dependent | Not verified | System managed | Recognizer/OEM dependent | POC only |
| Vosk | Bundled model | Standard Hindi model is not confirmed from the public Vosk model list | Small models roughly 36–100 MB; runtime roughly 300 MB | Apache-2.0 for common Indian-English/English models | Not preferred unless Hindi benchmark passes |
| Sherpa-ONNX | Bundled model can work fully offline | Verify selected multilingual/Whisper model | 75 MB to more than 1 GB depending on model | New native dependency and CPU/memory testing | Preferred fallback candidate |
| Whisper standalone | Bundled model can work fully offline | Hindi generally supported; Hinglish uncertain | Approximately 75 MB to 1.5 GB depending on variant | CPU/memory heavy; needs integration | Benchmark as alternative |

Model license, model card, memory usage and CPU benchmark must be verified before adding any model.

## E. Audio Recording and Encryption Approach

### Recommended capture architecture

Use `AudioRecord` for both recognition PCM input and recording rather than starting separate `MediaRecorder` and ASR services.

Recommended format:

- Mono PCM
- 16 kHz or model-selected sample rate
- 16-bit samples
- Chunked frames
- Streaming ASR processing
- Final PCM or AAC/Opus package saved after recording

### Encryption approach

- Generate one random voice-data data key per recording
- Wrap the data key using a separate Android Keystore key
- Encrypt audio and transcript with AES-GCM
- Store nonce and wrapped key metadata together with the file or in `VoiceCaptureEntity`
- Keep decrypted content and plaintext transcript only in memory when needed
- Store recordings below `context.filesDir/voice/captures/`
- Store transcripts below `context.filesDir/voice/transcripts/`
- Never place voice files in external storage or backup folders
- Never log transcript or plaintext PCM
- Delete temporary files after cancellation or capture failure

Existing `BackupCrypto.kt` contains Android Keystore AES-GCM patterns that should be reused or extracted to a shared cryptographic utility where appropriate.
Do not reuse the backup master key directly for voice data.

## F. Database Migration Requirements

The existing reminder database can remain schema-compatible for the MVP.

No change to `ReminderEntity` is required merely to save a voice-created reminder.

The voice implementation should add a separate `VoiceCaptureEntity` only if audio and transcript history must be persisted:

- Database remains `offline_reminders.db`
- Database version changes from `5` to `6`
- Add `VoiceCaptureEntity`
- Add migration `5 → 6`
- Link metadata to `ReminderEntity.id`
- Use foreign key `ON_DELETE_CASCADE`
- Do not add another Room database
- Do not use `fallbackToDestructiveMigration`
- Preserve existing version 1 → 5 migrations
- Add migration test for every upgrade path
- Add backup compatibility test

Voice metadata and encrypted files must not be restored by the normal reminder backup restore payload unless a complete, explicit design is later approved.

The existing `ReminderMigrationTest` already verifies 1 → 5 migration. It will need extension for 5 → 6 and deletion behavior.

## G. Risk Assessment

### Critical risks

- Android native ASR is not a guaranteed offline service
- Bundled ASR models can be too large or too slow on low-end devices
- Hindi/Hinglish multilingual recognition is not yet verified
- Audio and ASR need the microphone concurrently
- A second Room entity increases migration and restore complexity
- Voice transcript/recording cleanup must not break reminder deletion
- App Lock must cover voice settings and history
- PendingIntent request codes use `id.toInt()` and need a collision-safe plan

### Confirmed source-level risks

- `MainActivity.kt` contains UI, navigation and ViewModel logic
- Entity construction and duplicate validation are inside `AddEditReminderDialog`
- Database version is 5
- No ASR or microphone dependency exists
- Existing manifest has no `RECORD_AUDIO`
- `ReminderScheduler.kt` uses Int conversions for IDs
- Existing database migration test covers 1 → 5
- Existing backup payload exports only reminder and preference data
- Theme behavior is centralized in `ThemeManager`

### Real-device tests required

- Hindi recognition
- Hinglish recognition
- English recognition
- Offline mode with network disabled
- Missing language model
- Permission denied permanently
- Low-memory recording
- Microphone and loud alarm conflict
- App Lock
- Reboot
- DST/timezone
- Exact alarm denial
- Migration 5 → 6
- Backup/restore compatibility

## H. Phase-Wise Implementation Schedule

### Phase 1 – Architecture preparation

Extract common reminder validation and entity construction without rewriting existing UI behavior.

### Phase 2 – Offline ASR POC

Verify Android native runtime support first. If offline support is not reliable, benchmark a bundled Sherpa-ONNX model.

### Phase 3 – Voice capture and encryption

Add one PCM/microphone capture path, encrypted audio storage and encrypted transcript storage.

### Phase 4 – Offline parsing

Implement the structured parser, `DateTimeResolver` and clarification state machine.

### Phase 5 – Preview UI

Reuse existing theme and editor components. Require confirmation and prevent repeated save taps.

### Phase 6 – Database integration

Create voice metadata migration if approved. Use existing reminder entity, repository, DAO and ViewModel.

### Phase 7 – Alarm integration

Reuse `ReminderScheduler` and existing alarm receivers. Fix PendingIntent request-code collisions if approved.

### Phase 8 – Settings and privacy

Add voice history, transcript, delete, retention and storage usage UI.

### Phase 9 – Regression and real-device testing

Test manual reminders, alarm behavior, backup/restore, migration, themes, App Lock and offline ASR.

## I. Approval Required

Implementation has not started.

Before Phase 1 approval, the following implementation decisions are recommended:

1. Use Android native ASR as POC only.
2. Use a bundled Sherpa-ONNX offline model for guaranteed offline fallback after benchmark.
3. Keep `ReminderEntity` unchanged for the MVP.
4. Add `VoiceCaptureEntity` in the existing Room database through migration 5 → 6.
5. Keep voice captures outside reminder backups.
6. Share the existing AES-GCM/Keystore cryptographic approach but use a separate voice key.
7. Use one shared reminder validation and entity-construction path for manual and voice reminders.
