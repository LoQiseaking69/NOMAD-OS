<#
NOMAD OS build script for Windows (PowerShell 5.1 or 7+).

Sets up everything a debug build needs, then builds the APK:
  1. Finds a JDK 17+ (or downloads a portable Temurin 17 into .tools\).
  2. Finds the Android SDK (or downloads Google's command-line tools).
  3. Installs platform-tools, Android 35 and build-tools 35.0.0.
  4. Writes local.properties, runs the unit tests, then builds the APK.
  5. Copies the APK to dist\ (and installs it with adb if asked).

Usage (or double-click build.cmd):
  .\build.cmd [-AcceptLicenses] [-Clean] [-Install] [-Release] [-SkipTests]
    -AcceptLicenses  accept the Android SDK licenses without prompting
    -Clean           run gradle clean first
    -Install         install the APK on a connected device with adb
    -Release         build the release APK (signed if keystore.properties exists)
    -SkipTests       skip the unit tests

Environment overrides: ANDROID_HOME (SDK location), JAVA_HOME (JDK location).
#>
param(
    [switch]$AcceptLicenses,
    [switch]$Clean,
    [switch]$Install,
    [switch]$Release,
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'   # makes Invoke-WebRequest much faster on 5.1
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Root = $PSScriptRoot
Set-Location $Root

$Platform = 'android-35'
$BuildTools = '35.0.0'
$CmdlineToolsBuild = '13114758'
$JdkMajor = 17

function Log($msg)  { Write-Host "==> $msg" -ForegroundColor Cyan }
function Fail($msg) { Write-Host "ERROR: $msg" -ForegroundColor Red; exit 1 }

function Download($url, $dest) {
    Log "Downloading $url"
    Invoke-WebRequest -Uri $url -OutFile $dest -UseBasicParsing
}

function Run($exe, [string[]]$argList) {
    & $exe @argList
    if ($LASTEXITCODE -ne 0) { Fail "$exe exited with code $LASTEXITCODE" }
}

$Arch = if ($env:PROCESSOR_ARCHITECTURE -eq 'ARM64') { 'aarch64' } else { 'x64' }

# ---- 1. JDK -----------------------------------------------------------------
function Get-JavaMajor($javaExe) {
    if (-not (Test-Path $javaExe)) { return 0 }
    $out = (& cmd /c "`"$javaExe`" -version 2>&1") -join "`n"
    if ($out -match 'version "(\d+)(\.(\d+))?') {
        $major = [int]$Matches[1]
        if ($major -eq 1 -and $Matches[3]) { $major = [int]$Matches[3] }
        return $major
    }
    return 0
}

function Find-Jdk {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $candidates += (Join-Path $Root '.tools\jdk')
    $java = Get-Command java -ErrorAction SilentlyContinue
    if ($java) { $candidates += (Split-Path (Split-Path $java.Source -Parent) -Parent) }
    # Android Studio ships a JDK (jbr) that works for builds.
    $candidates += @(
        "$env:ProgramFiles\Android\Android Studio\jbr",
        "$env:LOCALAPPDATA\Programs\Android Studio\jbr"
    )
    foreach ($base in @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:ProgramFiles\Microsoft")) {
        if (Test-Path $base) { $candidates += (Get-ChildItem $base -Directory | ForEach-Object FullName) }
    }
    foreach ($dir in $candidates) {
        if (-not $dir) { continue }
        if ((Get-JavaMajor (Join-Path $dir 'bin\java.exe')) -ge $JdkMajor) { return $dir }
    }
    return $null
}

$JdkHome = Find-Jdk
if ($JdkHome) {
    Log "Using JDK at $JdkHome"
} else {
    Log "No JDK $JdkMajor+ found. Downloading portable Temurin $JdkMajor into .tools\jdk"
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("nomad-jdk-" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $tmp | Out-Null
    $zip = Join-Path $tmp 'jdk.zip'
    Download "https://api.adoptium.net/v3/binary/latest/$JdkMajor/ga/windows/$Arch/jdk/hotspot/normal/eclipse" $zip
    Expand-Archive -Path $zip -DestinationPath (Join-Path $tmp 'x') -Force
    $extracted = Get-ChildItem (Join-Path $tmp 'x') -Directory | Select-Object -First 1
    New-Item -ItemType Directory -Path (Join-Path $Root '.tools') -Force | Out-Null
    $target = Join-Path $Root '.tools\jdk'
    if (Test-Path $target) { Remove-Item $target -Recurse -Force }
    Move-Item $extracted.FullName $target
    Remove-Item $tmp -Recurse -Force
    $JdkHome = $target
}
$env:JAVA_HOME = $JdkHome
$env:Path = "$JdkHome\bin;$env:Path"

# ---- 2. Android SDK ----------------------------------------------------------
$Sdk = $env:ANDROID_HOME
if (-not $Sdk) { $Sdk = $env:ANDROID_SDK_ROOT }
if (-not $Sdk -and (Test-Path 'local.properties')) {
    $line = Get-Content 'local.properties' | Where-Object { $_ -like 'sdk.dir=*' } | Select-Object -First 1
    if ($line) { $Sdk = ($line.Substring(8) -replace '\\:', ':' -replace '\\\\', '\') }
}
if (-not $Sdk) { $Sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
New-Item -ItemType Directory -Path $Sdk -Force | Out-Null
$Sdk = (Resolve-Path $Sdk).Path
$env:ANDROID_HOME = $Sdk
Log "Using Android SDK at $Sdk"

$SdkManager = Join-Path $Sdk 'cmdline-tools\latest\bin\sdkmanager.bat'
if (-not (Test-Path $SdkManager)) {
    Log "Android command-line tools not found. Downloading them from Google"
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("nomad-clt-" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $tmp | Out-Null
    $zip = Join-Path $tmp 'clt.zip'
    Download "https://dl.google.com/android/repository/commandlinetools-win-${CmdlineToolsBuild}_latest.zip" $zip
    Expand-Archive -Path $zip -DestinationPath (Join-Path $tmp 'x') -Force
    New-Item -ItemType Directory -Path (Join-Path $Sdk 'cmdline-tools') -Force | Out-Null
    $latest = Join-Path $Sdk 'cmdline-tools\latest'
    if (Test-Path $latest) { Remove-Item $latest -Recurse -Force }
    Move-Item (Join-Path $tmp 'x\cmdline-tools') $latest
    Remove-Item $tmp -Recurse -Force
}

# ---- 3. SDK packages ---------------------------------------------------------
if ($AcceptLicenses) {
    Log "Accepting Android SDK licenses (-AcceptLicenses)"
    $yes = (1..30 | ForEach-Object { 'y' }) -join "`n"
    $yes | & $SdkManager "--sdk_root=$Sdk" --licenses | Out-Null
} elseif (-not (Test-Path (Join-Path $Sdk 'licenses\android-sdk-license'))) {
    Log "Review and accept the Android SDK licenses (or re-run with -AcceptLicenses)"
    Run $SdkManager @("--sdk_root=$Sdk", '--licenses')
}

$missing = @()
if (-not (Test-Path (Join-Path $Sdk 'platform-tools')))           { $missing += 'platform-tools' }
if (-not (Test-Path (Join-Path $Sdk "platforms\$Platform")))      { $missing += "platforms;$Platform" }
if (-not (Test-Path (Join-Path $Sdk "build-tools\$BuildTools")))  { $missing += "build-tools;$BuildTools" }
if ($missing.Count -gt 0) {
    Log "Installing SDK packages: $($missing -join ', ')"
    Run $SdkManager (@("--sdk_root=$Sdk") + $missing)
} else {
    Log "SDK packages already installed"
}

# ---- 4. Build ----------------------------------------------------------------
# Forward slashes keep local.properties free of escaping problems.
Set-Content -Path 'local.properties' -Value ("sdk.dir=" + ($Sdk -replace '\\', '/')) -Encoding ASCII

$tasks = @()
if ($Clean) { $tasks += 'clean' }
$variant = if ($Release) { 'release' } else { 'debug' }
$cap = if ($Release) { 'Release' } else { 'Debug' }
if (-not $SkipTests) { $tasks += "test${cap}UnitTest" }
$tasks += "assemble$cap"
Log "Running gradlew $($tasks -join ' ')"
Run (Join-Path $Root 'gradlew.bat') ($tasks + '--console=plain')

# ---- 5. Output ---------------------------------------------------------------
$outDir = Join-Path $Root "app\build\outputs\apk\$variant"
$apk = Get-ChildItem $outDir -Filter '*.apk' -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $apk) { Fail "Build finished but no APK was found in $outDir." }
$version = 'dev'
$m = Select-String -Path 'app\build.gradle.kts' -Pattern 'versionName\s*=\s*"([^"]+)"' | Select-Object -First 1
if ($m) { $version = $m.Matches[0].Groups[1].Value }
$suffix = $variant
if ($apk.Name -like '*unsigned*') { $suffix = "$variant-unsigned" }
New-Item -ItemType Directory -Path 'dist' -Force | Out-Null
$out = Join-Path $Root "dist\NOMAD-OS-$version-$suffix.apk"
Copy-Item $apk.FullName $out -Force
$sizeMb = [math]::Round((Get-Item $out).Length / 1MB, 1)
Log "APK ready: $out ($sizeMb MB)"
if ($suffix -like '*unsigned*') { Log "Release APK is unsigned: add keystore.properties to sign it (see README)." }

if ($Install) {
    if ($suffix -like '*unsigned*') { Fail "An unsigned APK can't be installed. Build debug, or add a release key." }
    $adb = Join-Path $Sdk 'platform-tools\adb.exe'
    cmd /c "`"$adb`" get-state >nul 2>&1"
    if ($LASTEXITCODE -ne 0) { Fail "No device found by adb. Connect a phone with USB debugging on." }
    Log "Installing on device"
    Run $adb @('install', '-r', $out)
}
