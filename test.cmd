@echo off
setlocal
cd /d "%~dp0"
set "JDK="
for /f "usebackq delims=" %%i in (`powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0find-jdk.ps1"`) do set "JDK=%%i"
if not defined JDK (echo JDK 22 nicht gefunden. & pause & exit /b 1)
set "JAVA_HOME=%JDK%"
set "PATH=%JDK%\bin;%PATH%"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0deps.ps1" -Test || (pause & exit /b 1)
if exist build\test rmdir /s /q build\test
mkdir build\test\classes build\test\test-classes
powershell -NoProfile -Command "$r=(Get-Location).Path; Get-ChildItem -Recurse -Filter *.java src\main\java | %% { $_.FullName.Substring($r.Length+1) -replace '\\','/' } | Set-Content -Encoding ascii build\test\main-sources.txt; Get-ChildItem -Recurse -Filter *.java src\test\java | %% { $_.FullName.Substring($r.Length+1) -replace '\\','/' } | Set-Content -Encoding ascii build\test\test-sources.txt"
javac --release 22 -encoding UTF-8 -d build\test\classes @build\test\main-sources.txt || (pause & exit /b 1)
xcopy /e /i /q /y src\main\resources build\test\classes >nul
for %%f in (lib\test\junit-platform-console-standalone-*.jar) do set "CONSOLE=%%f"
for %%f in (lib\sqlite-jdbc-*.jar) do set "SQLITE=%%f"
javac --release 22 -encoding UTF-8 -cp "build\test\classes;%CONSOLE%" -d build\test\test-classes @build\test\test-sources.txt || (pause & exit /b 1)
java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -jar "%CONSOLE%" execute --class-path "build\test\classes;build\test\test-classes;%SQLITE%" --scan-class-path build\test\test-classes --details=tree --disable-banner
pause
