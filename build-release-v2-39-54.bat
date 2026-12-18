@echo off
setlocal
cd /d "%~dp0"

set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "PATH=%JAVA_HOME%\bin;%PATH%"

echo(
echo === Step 0: stop stale Gradle daemons ===
call gradlew.bat --stop

echo(
echo === Pre-check: gradlew.bat size ===
for %%F in (gradlew.bat) do set /a GSIZE=%%~zF
if %GSIZE% LSS 1000 (
  echo ERROR: gradlew.bat is %GSIZE% bytes, expected ^>1000. Aborting.
  goto :end
)
echo gradlew.bat size OK: %GSIZE% bytes

echo(
echo === Building release v2.39.54 / versionCode 239 (WebView full port) ===
echo === no-daemon + stacktrace for clean packaging ===
call gradlew.bat :app:assembleRelease --no-daemon --stacktrace --console=plain
set "BUILD_RC=%ERRORLEVEL%"

echo(
echo === Build EXIT = %BUILD_RC% ===
echo(
echo === Release APK list (name / bytes / mtime) ===
if exist "app\build\outputs\apk\release\*.apk" (
  for %%F in ("app\build\outputs\apk\release\*.apk") do echo %%~nxF  %%~zF bytes  %%~tF
) else (
  echo NO release apk found
)

:end
echo(
echo === Done. Press any key to close. ===
pause
endlocal
