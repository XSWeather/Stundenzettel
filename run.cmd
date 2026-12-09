@echo off
setlocal
cd /d "%~dp0"
set "JDK="
for /f "usebackq delims=" %%i in (`powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0find-jdk.ps1"`) do set "JDK=%%i"
if not defined JDK goto nojdk
set "JAVA_HOME=%JDK%"
set "PATH=%JDK%\bin;%PATH%"
goto start
:nojdk
echo JDK 22 nicht gefunden und Download fehlgeschlagen.
pause
exit /b 1
:start
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0deps.ps1" || (pause & exit /b 1)
for %%f in (lib\sqlite-jdbc-*.jar) do set "SQLITE=%%f"
if exist build\run rmdir /s /q build\run
mkdir build\run
powershell -NoProfile -Command "$r=(Get-Location).Path; Get-ChildItem -Recurse -Filter *.java src\main\java | %% { $_.FullName.Substring($r.Length+1) -replace '\\','/' } | Set-Content -Encoding ascii build\run-sources.txt"
javac --release 22 -encoding UTF-8 -d build\run @build\run-sources.txt || (pause & exit /b 1)
xcopy /e /i /q /y src\main\resources build\run >nul
start "" javaw -cp "build\run;%SQLITE%" dev.yooproject.Main
