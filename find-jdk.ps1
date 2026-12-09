param([int]$Min = 22, [switch]$NoDownload)
$ErrorActionPreference = 'SilentlyContinue'
$ProgressPreference = 'SilentlyContinue'

function Say($message) { [Console]::Error.WriteLine($message) }

function Get-JdkMajor($jdkHome) {
    if (-not $jdkHome) { return 0 }
    $javac = Join-Path $jdkHome 'bin\javac.exe'
    if (-not (Test-Path $javac) -or -not (Test-Path (Join-Path $jdkHome 'bin\jpackage.exe'))) { return 0 }
    $text = (& $javac -version 2>&1 | Out-String)
    if ($text -match 'javac\s+(\d+)') { return [int]$Matches[1] }
    return 0
}

$found = @{}
function Add-Candidate($path) {
    if (-not $path) { return }
    $resolved = (Resolve-Path -LiteralPath $path -ErrorAction SilentlyContinue).Path
    if (-not $resolved -or $found.ContainsKey($resolved)) { return }
    $major = Get-JdkMajor $resolved
    if ($major -gt 0) { $found[$resolved] = $major }
}

Add-Candidate $env:JAVA_HOME
$onPath = (Get-Command javac.exe -ErrorAction SilentlyContinue).Source
if ($onPath) { Add-Candidate (Split-Path (Split-Path $onPath)) }

foreach ($key in 'HKLM:\SOFTWARE\JavaSoft\JDK', 'HKLM:\SOFTWARE\JavaSoft\Java Development Kit') {
    Get-ChildItem $key -ErrorAction SilentlyContinue | ForEach-Object { Add-Candidate (Get-ItemProperty $_.PSPath).JavaHome }
}

$pf86 = ${env:ProgramFiles(x86)}
$roots = @(
    "$env:USERPROFILE\.jdks", "$env:USERPROFILE\.gradle\jdks", "$env:USERPROFILE\.sdkman\candidates\java",
    "$env:USERPROFILE\scoop\apps", "$env:LOCALAPPDATA\Programs", "$env:LOCALAPPDATA\Stundenzettel-jdk",
    "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Zulu",
    "$env:ProgramFiles\BellSoft", "$env:ProgramFiles\Amazon Corretto", "$env:ProgramFiles\Semeru", "$env:ProgramFiles\Oracle",
    "$env:ProgramFiles\GraalVM", "$env:ProgramFiles\JetBrains", "$env:ProgramFiles\OpenJDK", "$env:ProgramFiles\AdoptOpenJDK",
    "$pf86\Java", "$pf86\Eclipse Adoptium", "$env:ProgramData\chocolatey\lib", "C:\Java", "C:\jdk"
)
foreach ($root in $roots) {
    if (-not (Test-Path $root)) { continue }
    Add-Candidate $root
    Get-ChildItem $root -Directory -Depth 3 -ErrorAction SilentlyContinue | ForEach-Object { Add-Candidate $_.FullName }
}

function Best() {
    $best = $found.GetEnumerator() | Where-Object { $_.Value -ge $Min } | Sort-Object Value -Descending | Select-Object -First 1
    return $best
}

if (-not (Best)) {
    Say "JDK $Min nicht in den ueblichen Ordnern gefunden - durchsuche den PC ..."
    foreach ($root in @($env:ProgramFiles, $pf86, $env:USERPROFILE, $env:LOCALAPPDATA, 'C:\', 'D:\')) {
        if (-not $root -or -not (Test-Path $root)) { continue }
        Get-ChildItem $root -Recurse -Depth 6 -Filter javac.exe -File -ErrorAction SilentlyContinue |
            ForEach-Object { Add-Candidate (Split-Path (Split-Path $_.FullName)) }
        if (Best) { break }
    }
}

$best = Best
if ($best) {
    Say "JDK $($best.Value): $($best.Key)"
    Write-Output $best.Key
    exit 0
}

if ($found.Count -gt 0) {
    Say "Gefundene JDKs sind zu alt (benoetigt: $Min oder neuer):"
    $found.GetEnumerator() | Sort-Object Value -Descending | ForEach-Object { Say "  $($_.Value)  $($_.Key)" }
} else {
    Say 'Kein vollstaendiges JDK (javac + jpackage) auf dem PC gefunden.'
}

if ($NoDownload) { exit 1 }

Say "Lade JDK $Min (Eclipse Temurin) herunter ..."
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $zip = Join-Path $env:TEMP "temurin-$Min.zip"
    $target = Join-Path $env:LOCALAPPDATA 'Stundenzettel-jdk'
    $url = "https://api.adoptium.net/v3/binary/latest/$Min/ga/windows/x64/jdk/hotspot/normal/eclipse"
    $ErrorActionPreference = 'Stop'
    Invoke-WebRequest -Uri $url -OutFile $zip -UseBasicParsing
    New-Item -ItemType Directory -Force $target | Out-Null
    Expand-Archive -Path $zip -DestinationPath $target -Force
    Remove-Item $zip -Force
    $ErrorActionPreference = 'SilentlyContinue'
    foreach ($dir in Get-ChildItem $target -Directory) {
        if ((Get-JdkMajor $dir.FullName) -ge $Min) {
            Say "JDK installiert in $($dir.FullName)"
            Write-Output $dir.FullName
            exit 0
        }
    }
} catch {
    Say "Download fehlgeschlagen: $($_.Exception.Message)"
}
exit 1
