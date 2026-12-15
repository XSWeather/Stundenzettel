$ErrorActionPreference = 'Stop'
Set-Location -Path $PSScriptRoot

$App = 'Stundenzettel'
$Version = '2.5.0'
$Vendor = 'YooProject'
$Main = 'dev.yooproject.Main'
$Modules = 'java.base,java.desktop,java.logging,java.net.http,java.sql,jdk.httpserver,jdk.crypto.ec,jdk.localedata'
$Jlink = '--strip-debug --no-header-files --no-man-pages --include-locales=de,en,ru,uk'
$UpgradeUuid = '6f1c8a42-3d5e-4b7a-9c21-5e8d0f4a7b13'

function Fail($message) { Write-Host "Fehler: $message" -ForegroundColor Red; exit 1 }

$jdk = (& "$PSScriptRoot\find-jdk.ps1" | Select-Object -Last 1)
if (-not $jdk) { Fail 'Kein JDK 22 gefunden und der Download ist fehlgeschlagen. Bitte JDK 22 installieren.' }
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$env:Path"
$javacVersion = (& javac -version 2>&1 | Out-String)
$major = if ($javacVersion -match '(\d+)') { [int]$Matches[1] } else { 0 }
if ($major -lt 22) { Fail "JDK 22 oder neuer wird benoetigt (gefunden: $javacVersion)." }

& "$PSScriptRoot\deps.ps1"
if (-not $?) { Fail 'Bibliotheken konnten nicht geladen werden.' }
Write-Host '> Kompilieren' -ForegroundColor Cyan
Remove-Item -Recurse -Force build, dist -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force build\classes, build\input, dist | Out-Null
$root = (Get-Location).Path
Get-ChildItem -Recurse -Filter *.java src\main\java | ForEach-Object { $_.FullName.Substring($root.Length + 1) -replace '\\', '/' } | Set-Content -Encoding ascii build\sources.txt
& javac --release 22 -encoding UTF-8 -Xlint:all -Xlint:-serial -d build\classes '@build\sources.txt'
if ($LASTEXITCODE -ne 0) { Fail 'Kompilierung fehlgeschlagen.' }
Copy-Item -Recurse -Force src\main\resources\* build\classes\
Copy-Item lib\sqlite-jdbc-*.jar build\input\
$sqliteJar = (Get-ChildItem build\input\sqlite-jdbc-*.jar | Select-Object -First 1).Name
Set-Content -Encoding ascii build\manifest.txt "Class-Path: $sqliteJar"
& jar --create --file "build\input\$App.jar" --main-class $Main --manifest build\manifest.txt -C build\classes .
Copy-Item build\input\*.jar dist\

$common = @(
  '--name', $App, '--app-version', $Version, '--vendor', $Vendor,
  '--description', 'Arbeitszeiterfassung mit Stempeluhr und signierten Monatsberichten',
  '--copyright', "(c) $((Get-Date).Year) $Vendor",
  '--input', 'build\input', '--main-jar', "$App.jar", '--main-class', $Main,
  '--add-modules', $Modules, '--jlink-options', $Jlink,
  '--java-options', '-Dfile.encoding=UTF-8', '--java-options', '-Xmx512m',
  '--icon', 'packaging\windows\Stundenzettel.ico',
  '--dest', 'dist'
)

Write-Host '> Portable Version (Ordner mit Stundenzettel.exe)' -ForegroundColor Cyan
& jpackage @common --type app-image
if ($LASTEXITCODE -ne 0) { Fail 'jpackage app-image fehlgeschlagen.' }

function Test-Wix { [bool]((Get-Command candle.exe -ErrorAction SilentlyContinue) -or (Get-Command wix.exe -ErrorAction SilentlyContinue)) }
if (-not (Test-Wix)) {
  $wixRoots = @($env:WIX, "${env:ProgramFiles(x86)}", $env:ProgramFiles, "$env:USERPROFILE\.dotnet\tools", "$env:LOCALAPPDATA\Programs") | Where-Object { $_ -and (Test-Path $_) }
  foreach ($r in $wixRoots) {
    $hit = Get-ChildItem $r -Recurse -Depth 3 -Include candle.exe, wix.exe -File -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($hit) { $env:Path = "$($hit.DirectoryName);$env:Path"; break }
  }
}
$wix = Test-Wix
if (-not $wix) {
  Write-Host ''
  Write-Host 'WiX Toolset wurde nicht gefunden - es wird nur die portable Version erstellt.' -ForegroundColor Yellow
  Write-Host 'Fuer einen Installer (.exe/.msi): WiX Toolset 3.14 installieren und dieses Skript erneut starten.' -ForegroundColor Yellow
} else {
  $installer = @(
    '--win-menu', '--win-menu-group', $App, '--win-shortcut', '--win-shortcut-prompt',
    '--win-dir-chooser', '--win-per-user-install', '--win-upgrade-uuid', $UpgradeUuid
  )
  Write-Host '> Installer (.exe)' -ForegroundColor Cyan
  & jpackage @common @installer --type exe
  if ($LASTEXITCODE -ne 0) { Fail 'jpackage exe fehlgeschlagen.' }
  Write-Host '> Installer (.msi)' -ForegroundColor Cyan
  & jpackage @common @installer --type msi
  if ($LASTEXITCODE -ne 0) { Fail 'jpackage msi fehlgeschlagen.' }
}

Write-Host ''
Write-Host 'Fertig. Ergebnis im Ordner dist\:' -ForegroundColor Green
Get-ChildItem dist | ForEach-Object { '  ' + $_.Name }
