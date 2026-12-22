# MyTick

A local-first Android reminder application built with Kotlin, Jetpack Compose, Room, AlarmManager, notifications, and local preferences. Optional encrypted backups can be saved to a user-selected folder on device storage or an SD card.

## Build requirements

- Android Studio 2026 or newer
- JDK 17
- Android SDK Platform 36
- Android Build Tools 36.0.0

Open the project folder in Android Studio, wait for Gradle sync, and run `app` on a device or emulator.

## Command-line build

```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.21.103-hotspot"
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
.\gradlew.bat testDebugUnitTest
```

APK packaging targets ARM64 (`arm64-v8a`) only.

Debug APK: `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

Release APK: `app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk` unless signing is configured.

## Privacy and encrypted backups

Reminders remain on-device unless the user sets up and runs a backup. Backup archives are compressed and encrypted on-device with AES-GCM before being saved as files in the selected local folder. The backup passkey must be 6–18 characters. Setup requires two custom recovery questions and optionally a third; any two correct answers can recover the backup and reset the passkey. Answers are case-insensitive, must be at least eight characters, and should not be easy to guess. The two tabs in Backup Security let users change the passkey (verify the current passkey or two recovery answers) or replace recovery questions (verify at least two current answers). Saving either change queues an updated local backup. Losing the passkey and enough recovery answers makes a backup unrecoverable. Backups are not uploaded to a server.

The selected `MyTick` folder keeps one current backup. MyTick writes and verifies a new encrypted backup before removing older MyTick backup files. Backups made by older releases remain restorable with their passkey; releases before question-based recovery do not support answer recovery.

App Lock requires an App Password and can also use a 6–12 digit app PIN, a 3×3 app pattern, or Android-managed device authentication. The device option uses the system prompt and accepts the authentication supported/configured by Android, such as a biometric or device PIN, pattern, or password; MyTick does not store the device credential. App credentials are salted, hashed, and encrypted with an Android Keystore key and are not included in backups. Opening App Lock settings requires the App Password. If it is forgotten, reset requires the device screen credential and clears all App Lock methods without deleting reminders or backups. App Lock also hides reminder details in notifications and the alarm screen.

After encrypted backup setup, a weekly recovery-details reminder is enabled by default and can be disabled in Backup & Restore settings. The notification does not contain the passkey or recovery answers.

Turn on **Backup** to show its folder and schedule controls. The folder picker opens at Downloads by default; after you approve a location, MyTick creates a `MyTick` subfolder there. Choose backups immediately after saved changes, daily at a selected time, weekly on a selected day and time, or monthly on a selected date and time. Android may defer scheduled work while the device is idle.

Android does not notify apps when uninstall begins, so MyTick cannot trigger a special backup at uninstall time. Use the selected automatic schedule or **Back Up Now** before uninstalling, and check that the latest backup completed.

On a reinstall, MyTick asks whether to restore or start fresh. To restore, choose the same storage location, select the MyTick backup, and verify it with the passkey or two recovery answers. Recovery by answers requires setting a new passkey. MyTick verifies the encrypted file before replacing the reminders on the new installation; choosing **New installation** skips restore and opens an empty MyTick setup.

## Reminder behavior

- New reminders default to a future time; calendar-created reminders on a future date default to 9:00 AM.
- The reminder time editor uses a 24-hour dial; drag the hand to change hours or minutes.
- Pin a **+ Reminder** shortcut from **Settings → General settings** to open the add-reminder form directly from the home screen.
- An unacknowledged alarm stays active and appears under **Overdue**; a recurring reminder advances after it is completed or stopped.
- Deleting a recurring reminder can remove one occurrence while keeping later repeats, or delete the entire series.
- Reminders can be paused and resumed from their details, and upcoming reminders are grouped by their next scheduled date.
- Notification reminders provide Snooze and Stop actions; dismissing one snoozes it using the configured interval.

## Platform limitations

- Android 12+ requires exact-alarm access for exact scheduling. The app explains and links to system settings when denied.
- Android 13+ requires notification permission.
- Loud alarms use a foreground service and vibration where supported. OEM battery settings and Do Not Disturb may affect playback.
- Full-screen alarm presentation depends on Android policy and OEM permission; a foreground alarm notification and local alarm activity are provided.
