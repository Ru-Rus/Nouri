@echo off
setlocal
pushd "%~dp0"
set "NOURI_ADB=adb"
if defined ANDROID_HOME set "NOURI_ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not defined ANDROID_HOME if defined ANDROID_SDK_ROOT set "NOURI_ADB=%ANDROID_SDK_ROOT%\platform-tools\adb.exe"
call "%~dp0gradlew.bat" assembleDebug --console=plain
if errorlevel 1 goto failed
"%NOURI_ADB%" install -r "%~dp0app\build\outputs\apk\debug\app-debug.apk"
if errorlevel 1 goto failed
"%NOURI_ADB%" shell am start -n com.nouri.app/.MainActivity
if errorlevel 1 goto failed
echo Nouri updated. You can disconnect USB and use your AI chat handoff normally.
popd
exit /b 0
:failed
echo Update failed. Check the Android SDK, USB authorization, and that exactly one phone is connected.
popd
exit /b 1
