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

if not exist "MyTick-release.apk" (
    echo MyTick-release.apk is missing. Extract the complete ZIP first.
    exit /b 1
)

"%SDK%\platform-tools\adb.exe" get-state >nul 2>&1
if errorlevel 1 (
    echo Connect one Android device with USB debugging enabled and authorize this computer.
    exit /b 1
)

"%SDK%\platform-tools\adb.exe" install -r "MyTick-release.apk"
if errorlevel 1 exit /b 1
"%SDK%\platform-tools\adb.exe" shell monkey -p com.offline.reminder -c android.intent.category.LAUNCHER 1
echo Production MyTick was installed. Find it in the device app list.
