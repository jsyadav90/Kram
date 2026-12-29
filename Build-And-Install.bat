@echo off
setlocal

set "SDK=%ANDROID_SDK_ROOT%"
if not defined SDK set "SDK=%ANDROID_HOME%"
if not defined SDK set "SDK=%LOCALAPPDATA%\Android\Sdk"

if not exist "%SDK%\platform-tools\adb.exe" (
    echo Android SDK platform-tools were not found.
    echo Install the Android SDK or set ANDROID_SDK_ROOT, then run this again.
    exit /b 1
)

if not exist "local.properties" (
    powershell -NoProfile -Command "'sdk.dir=' + ($env:SDK).Replace('\','/') | Set-Content -Encoding ASCII local.properties"
    if errorlevel 1 exit /b 1
)

call gradlew.bat :app:assembleDebug
if errorlevel 1 exit /b 1

set "APK=app\build\outputs\apk\debug\app-arm64-v8a-debug.apk"
if not exist "%APK%" (
    echo Build completed, but the expected arm64-v8a APK was not found:
    echo %APK%
    exit /b 1
)

"%SDK%\platform-tools\adb.exe" get-state >nul 2>&1
if errorlevel 1 (
    echo Debug APK built successfully:
    echo %APK%
    echo Connect and authorize one Android device, then run this file again to install it.
    exit /b 0
)

"%SDK%\platform-tools\adb.exe" install -r "%APK%"
if errorlevel 1 exit /b 1
"%SDK%\platform-tools\adb.exe" shell monkey -p com.offline.reminder.debug -c android.intent.category.LAUNCHER 1
echo Debug MyTick was installed. Find it in the device app list.
