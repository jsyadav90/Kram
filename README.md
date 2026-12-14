# Offline Reminder

A local-first Android reminder application built with Kotlin, Jetpack Compose, Room, AlarmManager, notifications, and local preferences. Optional encrypted Google Drive backup is available when configured and explicitly connected.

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

Reminders remain on-device unless the user sets up and runs a backup. Backup archives are compressed and encrypted on-device with AES-GCM before being uploaded to the app's hidden Google Drive `appDataFolder`; Google receives encrypted archive contents and key-wrapping metadata, not a plaintext copy of reminders. A separate backup passphrase or its recovery code is required to restore on another device. Losing both makes those backups unrecoverable. The app does not have a server-side recovery mechanism.

App Lock uses a local verifier protected by Android Keystore. Local security-question verifiers for same-device passphrase reset are encrypted by Android Keystore and are not included in cloud backups. App Lock also hides reminder details in notifications and the alarm screen.

After encrypted backup setup, a weekly recovery-details reminder is enabled by default and can be disabled in Backup & Restore settings. The notification does not contain the passphrase or recovery code.

The app requires Internet access for the optional Drive feature. Drive backup requires an Android OAuth client registered in Google Cloud for the app's application ID and signing-certificate SHA-1 fingerprint. Without that configuration, local reminder and alarm features continue to work, but Google authorization and live backup cannot be verified.

## Reminder behavior

- New reminders default to a future time; calendar-created reminders on a future date default to 9:00 AM.
- An unacknowledged alarm stays active and appears under **Overdue**; a recurring reminder advances after it is completed or stopped.
- Deleting a recurring reminder can remove one occurrence while keeping later repeats, or delete the entire series.
- Reminders can be paused and resumed from their details, and upcoming reminders are grouped by their next scheduled date.
- Notification reminders provide Snooze and Stop actions; dismissing one snoozes it using the configured interval.

## Platform limitations

- Android 12+ requires exact-alarm access for exact scheduling. The app explains and links to system settings when denied.
- Android 13+ requires notification permission.
- Loud alarms use a foreground service and vibration where supported. OEM battery settings and Do Not Disturb may affect playback.
- Full-screen alarm presentation depends on Android policy and OEM permission; a foreground alarm notification and local alarm activity are provided.
