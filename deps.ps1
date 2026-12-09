# Laedt die Bibliotheken von Maven Central nach lib\ und prueft die SHA-1-Pruefsumme.
#   deps.ps1          SQLite-JDBC-Treiber
#   deps.ps1 -Test    zusaetzlich JUnit
param([switch]$Test)
$ErrorActionPreference = 'Stop'
Set-Location -Path $PSScriptRoot
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$SqliteVersion = '3.54.1.0'
$JunitVersion = '6.1.3'
$Central = 'https://repo1.maven.org/maven2'

function Fetch($path, $target) {
  if (Test-Path $target) { return }
  New-Item -ItemType Directory -Force (Split-Path $target) | Out-Null
  Write-Host "> Lade $(Split-Path $target -Leaf)" -ForegroundColor Cyan
  $url = "$Central/$path"
  Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile "$target.part"
  $expected = ((Invoke-WebRequest -UseBasicParsing -Uri "$url.sha1").Content.ToString().Trim()).Substring(0, 40).ToLower()
  $actual = (Get-FileHash -Algorithm SHA1 "$target.part").Hash.ToLower()
  if ($expected -ne $actual) {
    Remove-Item "$target.part"
    throw "Pruefsumme von $(Split-Path $target -Leaf) stimmt nicht ($actual / $expected)."
  }
  Move-Item "$target.part" $target
}

Fetch "org/xerial/sqlite-jdbc/$SqliteVersion/sqlite-jdbc-$SqliteVersion.jar" "lib\sqlite-jdbc-$SqliteVersion.jar"
if ($Test) {
  Fetch "org/junit/platform/junit-platform-console-standalone/$JunitVersion/junit-platform-console-standalone-$JunitVersion.jar" "lib\test\junit-platform-console-standalone-$JunitVersion.jar"
}
