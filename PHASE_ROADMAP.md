# MyTick Offline Voice Assistant – Phase Roadmap

This file is the single phase-wise implementation checklist for MyTick.
Only the explicitly approved phases should be implemented.

## Phase 0 – Project Inspection and Approval

**Status:** COMPLETED

### Scope

- Inspect the existing project
- Verify architecture and current source code
- Identify reusable reminder components
- Identify database, alarm and settings behavior
- Identify offline speech, audio and privacy requirements
- Prepare the initial technical report

### Output

- `report/report.md`

### Rules

- No implementation
- No source changes
- No new dependencies
- No voice functionality

---

## Phase 1 – Architecture Preparation

**Status:** COMPLETED

### Completed Work

- Extract shared reminder validation
- Extract shared `ReminderEntity` construction
- Centralize reminder ID generation
- Add a shared confirmed-save pipeline
- Improve `PendingIntent` request identity
- Preserve existing Room database version 5
- Preserve manual Add/Edit behavior
- Add focused Phase 1 unit tests

### Main Files

- `app/src/main/java/com/offline/reminder/common/`
- `app/src/main/java/com/offline/reminder/MainActivity.kt`
- `app/src/main/java/com/offline/reminder/ReminderScheduler.kt`
- `app/src/test/java/com/offline/reminder/common/`

### Output

- `report/phase1.md`

### Restrictions

- No speech recognition
- No microphone UI
- No NLP/parser
- No database migration
- No voice database entity
- No audio or transcript storage

---

## Phase 2 – Offline Speech Recognition POC

**Status:** COMPLETED

### Completed Work

- Add microphone entry point
- Add `RECORD_AUDIO` runtime permission handling
- Add Android `SpeechRecognizer` POC
- Add `RecognizerIntent`
- Add offline-preferred recognition mode
- Add Hindi, Hinglish and English locale choices
- Add partial and final transcript UI
- Add listening, processing, cancellation and error states
- Add network guard to prevent recognition while network connectivity is active

### Main Files

- `app/src/main/java/com/offline/reminder/voice/OfflineSpeechModels.kt`
- `app/src/main/java/com/offline/reminder/voice/OfflineSpeechManager.kt`
- `app/src/main/java/com/offline/reminder/voice/OfflineSpeechDialog.kt`
- `app/src/test/java/com/offline/reminder/voice/`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/offline/reminder/MainActivity.kt`

### Output

- `report/phase2Report.md`

### Remaining Verification

- Actual offline recognition on a real supported device
- Hindi recognition accuracy
- Hinglish recognition accuracy
- English recognition accuracy
- Complete network/traffic verification
- App-originated network monitoring

### Restrictions

- No reminder parsing
- No date/time resolver
- No reminder preview
- No reminder saving
- No voice audio storage
- No transcript database storage
- No bundled speech model

---

## Phase 3 – Bundled Offline ASR and Audio Capture

**Status:** NOT STARTED

### Work to Complete

- Choose the final offline ASR engine
- Select and license Hindi/multilingual models
- Verify bundled model size and memory usage
- Verify ARM64 compatibility
- Add offline model assets or package extraction
- Implement real-time microphone PCM capture
- Implement recognition state lifecycle
- Implement explicit offline fallback state
- Prohibit all online recognition fallback
- Verify Hindi, Hinglish and English recognition on real devices

### Required Before Implementation

- App-store/device compatibility approval
- Model selection approval
- License approval
- Model size approval
- CPU/memory budget approval

### Restrictions

- Do not use Android native `SpeechRecognizer` as the final guarantee of offline operation without verification
- Do not silently download speech models
- Do not use online fallback
- Do not add HTTP or cloud speech dependencies
- Do not start NLP or reminder parsing in this phase

---

## Phase 4 – Offline Language Understanding

**Status:** NOT STARTED

### Work to Complete

- Add structured reminder draft model
- Add local Hindi/Hinglish/English intent parser
- Extract title and description
- Extract date, time and timezone
- Extract due date
- Extract priority and reminder type
- Extract repeat type and interval
- Extract weekdays and repeat end
- Add missing-field information
- Add ambiguity information
- Add confidence information
- Detect multiple reminder actions

### Rules

- One voice command creates one reminder
- Do not silently assign missing priority
- Do not assume AM/PM
- Do not assume missing title
- Do not assume missing date or time
- Ask clarification for ambiguous values
- Use local processing only
- Reuse `ReminderEntity`, repository and scheduler

---

## Phase 5 – Date and Time Resolution

**Status:** NOT STARTED

### Work to Complete

- Create a dedicated `DateTimeResolver`
- Support today and tomorrow
- Support Hindi `kal` and `parso`
- Support next/coming weekdays
- Support relative minutes and hours
- Support next week and next month
- Support specific calendar dates
- Support daily, weekly, monthly and yearly repeats
- Resolve with `java.time`
- Use `ZoneId.systemDefault()`
- Handle midnight and noon
- Handle month/year boundaries
- Handle DST
- Reject past date/time values
- Ask clarification for unresolved AM/PM values
- Ask clarification for invalid or ambiguous dates

### Restrictions

- Do not hardcode IST or another timezone
- Do not silently guess AM/PM
- Do not silently repair invalid dates

---

## Phase 6 – Clarification State Machine

**Status:** NOT STARTED

### Work to Complete

- Add idle, listening, processing and clarification states
- Add pending reminder draft
- Add missing-field clarification
- Add ambiguous AM/PM clarification
- Add multiple-action clarification
- Add unclear-title clarification
- Preserve a single pending draft while clarification continues
- Allow cancellation at every state
- Prevent accidental duplicate reminders

### Restrictions

- Do not create separate drafts for separate clarification responses
- Do not save before preview confirmation

---

## Phase 7 – Reminder Preview and Editing

**Status:** NOT STARTED

### Work to Complete

- Add voice reminder preview dialog/screen
- Show title
- Show description
- Show date and time
- Show timezone
- Show priority
- Show reminder type
- Show repeat settings
- Show due date
- Show sound and vibration
- Add Edit action
- Add Cancel action
- Add explicit Confirm and Save action
- Reuse existing theme tokens
- Prevent repeated save taps

### Restrictions

- Do not redesign reminder cards
- Do not introduce new theme colors
- Do not save before explicit confirmation
- Reuse `AddEditReminderDialog` logic wherever practical

---

## Phase 8 – Existing Database Integration

**Status:** NOT STARTED

### Work to Complete

- Convert confirmed voice draft to existing `ReminderEntity`
- Reuse shared `ReminderValidator`
- Reuse `ReminderEntityFactory`
- Reuse `ReminderViewModel.saveConfirmed/updateConfirmed`
- Reuse `ReminderRepository`
- Reuse `ReminderDao`
- Reuse existing Room database
- Show the confirmed reminder in Home
- Show recurring occurrences in Calendar

### Database Restrictions

- Do not add a second reminder entity
- Do not add a second reminder database
- Do not add a voice field to `ReminderEntity` without clear technical approval
- Database version remains 5 until a separately approved migration
- No destructive migration
- Preserve existing records

---

## Phase 9 – Alarm Integration

**Status:** NOT STARTED

### Work to Complete

- Verify existing `ReminderScheduler.schedule`
- Verify exact alarm permission behavior
- Verify repeat scheduling
- Verify snooze behavior
- Verify stop behavior
- Verify reboot recovery
- Verify notification behavior
- Verify full-screen alarm behavior
- Verify PendingIntent cancellation compatibility
- Verify voice-created reminders use the existing alarm path

### Restrictions

- Do not add a separate alarm manager
- Do not replace existing alarm receivers
- Do not duplicate notification channels or playback logic

---

## Phase 10 – Encrypted Voice Audio and Transcript Storage

**Status:** NOT STARTED

### Work to Complete

- Add separate voice capture metadata entity only if approved
- Encrypt audio with AES-GCM
- Encrypt transcripts
- Generate a separate Android Keystore-backed voice key
- Store audio in app-private storage
- Store only file references in metadata
- Add delete recording
- Add delete all voice history
- Add configurable retention
- Default retention 30 days
- Delete expired voice data
- Delete temporary files after cancellation
- Gracefully handle missing/corrupted files

### Database and Backup Restrictions

- No voice data in normal reminder backups unless separately approved
- Existing reminder database is the only reminder database
- Any metadata migration must be version 6 or later
- Add migration 5 → 6 only after approval
- Add a Room migration test
- No destructive migration

---

## Phase 11 – Voice History and Settings

**Status:** NOT STARTED

### Work to Complete

- Add Voice Data settings section
- View saved recordings
- View encrypted transcripts
- Play saved recordings
- Delete one recording
- Delete all voice history
- Change retention period
- Show voice storage usage
- Respect existing App Lock
- Add App Lock protection for transcript/history screens

### Restrictions

- Do not break existing Settings navigation
- Do not introduce a new settings framework
- Reuse existing theme tokens

---

## Phase 12 – Full Testing and Regression

**Status:** NOT STARTED

### Unit Tests

- Speech state
- Permission denied
- Recognition failure
- Empty recognition
- Missing language model
- Hindi parsing
- Hinglish parsing
- English parsing
- Relative dates
- AM/PM ambiguity
- Missing fields
- Multiple reminder actions
- Duplicate validation
- ID generation
- Entity construction

### Instrumentation Tests

- Voice dialog UI
- Microphone permission
- Offline recognition
- Reminder preview
- Edit/cancel/save
- Database insert/edit/delete
- Migration
- Voice retention
- Audio encryption
- Transcript encryption
- App Lock
- Backup/restore compatibility

### Manual Regression

- Home
- Calendar
- Add reminder
- Edit reminder
- Search
- Filter
- Snooze
- Stop
- Recurrence
- Notifications
- Alarm sound
- App Lock
- Backup and restore
- All themes

### Real-Device Requirements

- Offline recognition
- Hindi/Hinglish/English accuracy
- Airplane Mode
- Wi-Fi disabled
- Mobile data disabled
- Network traffic monitoring
- Alarm and reboot behavior
- OEM battery behavior
- Full-screen intent behavior
- Microphone and alarm interaction

---

## Mandatory Rules for Every Future Phase

1. Start only the explicitly approved phase.
2. Do not implement later phases automatically.
3. Do not create a second reminder database or entity.
4. Do not create duplicate repositories or schedulers.
5. Do not use online speech recognition.
6. Do not use cloud AI or external NLP APIs.
7. Do not transmit voice audio or transcripts.
8. Do not hardcode encryption keys.
9. Do not change existing manual reminder behavior without a regression test.
10. Do not redesign existing reminder cards or themes.
11. Report completed files and remaining limitations after each phase.
12. Wait for explicit approval before starting the next phase.
