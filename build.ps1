<#
NOMAD OS build script for Windows (PowerShell 5.1 or 7+). Untested on a real Windows machine
by its author's tooling: please report the first lines of any error.

Sets up everything a build needs, then builds the APK:
  0. Checks PowerShell, free disk space and the folder path.
  1. Finds a JDK 17+ (or downloads a portable Temurin 17 into .tools\).
  2. Finds the Android SDK (or downloads Google's command-line tools).
  3. Installs platform-tools, Android 35 and build-tools 35.0.0.
  4. Writes local.properties, runs the unit tests, then builds the APK (log in build-logs\).
  5. Copies the APK and its SHA-256 to dist\ and prints the path (and installs it if asked).

Usage (or double-click build.cmd):
  .\build.cmd [-AcceptLicenses] [-CheckOnly] [-Clean] [-Install] [-Release] [-SkipTests]
    -AcceptLicenses  accept the Android SDK licenses (needed once per computer)
    -CheckOnly       only report what is installed and what a build would download
    -Clean           run gradle clean first
    -Install         install the APK on a connected phone with adb
    -Release         build the release APK (signed if keystore.properties exists)
    -SkipTests       skip the unit tests

Environment overrides: ANDROID_HOME (SDK location), JAVA_HOME (JDK location).
#>
param(
    [switch]$AcceptLicenses,
    [switch]$CheckOnly,
    [switch]$Clean,
    [switch]$Install,
    [switch]$Release,
    [switch]$SkipTests
)

$ProjectSlug = 'nomad-os'
$NeedGb = 6
$JdkMajor = 17
$JdkExact = $false
$CmdlineToolsBuild = '13114758'
$SdkPackages = @('platform-tools', 'platforms;android-35', 'build-tools;35.0.0')

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'   # makes Invoke-WebRequest much faster on 5.1
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Root = $PSScriptRoot
Set-Location $Root

function Log($msg)  { Write-Host "==> $msg" -ForegroundColor Cyan }
function Warn($msg) { Write-Host "WARN: $msg" -ForegroundColor Yellow }
function Ok($msg)   { Write-Host "  ok  $msg" -ForegroundColor Green }
function Fail($msg) { Write-Host ""; Write-Host "ERROR: $msg" -ForegroundColor Red; exit 1 }

# Downloads with three tries, so a dropped connection doesn't end the build.
function Download($url, $dest) {
    for ($try = 1; $try -le 3; $try++) {
        try {
            Log "Downloading $url"
            Invoke-WebRequest -Uri $url -OutFile $dest -UseBasicParsing
            return
        } catch {
            if ($try -eq 3) { Fail "Could not download $url`n       $($_.Exception.Message)`n       Check your internet connection, proxy or firewall, then run the script again." }
            Warn "Download failed ($($_.Exception.Message)). Retrying in 5 seconds."
            Start-Sleep -Seconds 5
        }
    }
}

function Run($exe, [string[]]$argList) {
    & $exe @argList
    if ($LASTEXITCODE -ne 0) { Fail "$exe exited with code $LASTEXITCODE" }
}

$Arch = if ($env:PROCESSOR_ARCHITECTURE -eq 'ARM64') { 'aarch64' } else { 'x64' }

# local.properties is read as ISO-8859-1: characters outside ASCII are written as \uXXXX.
function ConvertTo-PropertiesValue([string]$value) {
    $sb = New-Object System.Text.StringBuilder
    foreach ($ch in ($value -replace '\\', '/').ToCharArray()) {
        if ([int]$ch -gt 126) { [void]$sb.AppendFormat('\u{0:x4}', [int]$ch) }
        elseif ($ch -eq ':') { [void]$sb.Append('\:') }
        else { [void]$sb.Append($ch) }
    }
    return $sb.ToString()
}
function ConvertFrom-PropertiesValue([string]$value) {
    $v = [regex]::Replace($value, '\\u([0-9a-fA-F]{4})', { param($m) [string][char][Convert]::ToInt32($m.Groups[1].Value, 16) })
    return ($v -replace '\\:', ':' -replace '\\\\', '\')
}

# ---- 0. Preflight --------------------------------------------------------------
Log "Checking this computer"
if ($PSVersionTable.PSVersion.Major -lt 5) { Fail "PowerShell 5.1 or newer is required (this is $($PSVersionTable.PSVersion))." }
Ok "PowerShell $($PSVersionTable.PSVersion)"
if ($Root -match '[^\x20-\x7E]') {
    Warn "The folder path has non-English characters: $Root`n      Gradle and Android tools can fail on such paths. If the build fails, move the folder to something like C:\src\$ProjectSlug."
}
if ($Root -like '*OneDrive*') {
    Warn "The project is inside OneDrive, whose syncing can lock build files. A folder like C:\src\$ProjectSlug is more reliable."
}
try {
    $drive = (Get-Item $Root).PSDrive
    if ($drive -and $drive.Free) {
        $freeGb = [math]::Floor($drive.Free / 1GB)
        if ($freeGb -lt $NeedGb) { Fail "Only $freeGb GB free on drive $($drive.Name):. This build needs about $NeedGb GB (Android SDK, Gradle caches and build output)." }
        Ok "$freeGb GB free on drive $($drive.Name):"
    }
} catch { Warn "Could not check free disk space: $($_.Exception.Message)" }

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
    foreach ($base in @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Zulu")) {
        if (Test-Path $base) { $candidates += (Get-ChildItem $base -Directory | ForEach-Object FullName) }
    }
    foreach ($dir in $candidates) {
        if (-not $dir) { continue }
        $major = Get-JavaMajor (Join-Path $dir 'bin\java.exe')
        # Projects with a Gradle toolchain need exactly that JDK; others accept newer ones.
        if (($JdkExact -and $major -eq $JdkMajor) -or (-not $JdkExact -and $major -ge $JdkMajor)) { return $dir }
    }
    return $null
}

$JdkHome = Find-Jdk
if ($JdkHome) {
    Ok "JDK at $JdkHome"
} elseif ($CheckOnly) {
    Warn "No suitable JDK $JdkMajor found. A build would download a portable Temurin $JdkMajor into .tools\jdk."
} else {
    Log "No suitable JDK $JdkMajor found. Downloading portable Temurin $JdkMajor into .tools\jdk"
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("$ProjectSlug-jdk-" + [guid]::NewGuid())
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
    Ok "JDK at $JdkHome"
}
if ($JdkHome) {
    $env:JAVA_HOME = $JdkHome
    $env:Path = "$JdkHome\bin;$env:Path"
}

# ---- 2. Android SDK ----------------------------------------------------------
$Sdk = $env:ANDROID_HOME
if (-not $Sdk) { $Sdk = $env:ANDROID_SDK_ROOT }
if (-not $Sdk -and (Test-Path 'local.properties')) {
    $line = Get-Content 'local.properties' | Where-Object { $_ -like 'sdk.dir=*' } | Select-Object -First 1
    if ($line) { $Sdk = ConvertFrom-PropertiesValue $line.Substring(8) }
}
if (-not $Sdk) { $Sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
if ($Sdk -match ' ') { Warn "The Android SDK path has a space ($Sdk). The NDK and CMake can fail on such paths; set ANDROID_HOME to a path without spaces if the build fails." }
New-Item -ItemType Directory -Path $Sdk -Force | Out-Null
$Sdk = (Resolve-Path $Sdk).Path
$env:ANDROID_HOME = $Sdk
Ok "Android SDK at $Sdk"

$SdkManager = Join-Path $Sdk 'cmdline-tools\latest\bin\sdkmanager.bat'
if (-not (Test-Path $SdkManager)) {
    if ($CheckOnly) {
        Warn "Android command-line tools are not installed. A build would download them from Google."
    } else {
        Log "Android command-line tools not found. Downloading them from Google"
        $tmp = Join-Path ([IO.Path]::GetTempPath()) ("$ProjectSlug-clt-" + [guid]::NewGuid())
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
}

# ---- 3. SDK packages ---------------------------------------------------------
$licensed = Test-Path (Join-Path $Sdk 'licenses\android-sdk-license')
$missing = @()
foreach ($p in $SdkPackages) {
    $dir = Join-Path $Sdk ($p -replace ';', '\')
    if (-not (Test-Path $dir)) { $missing += $p }
}
if ($CheckOnly) {
    if ($licensed) { Ok "Android SDK licenses accepted" } else { Warn "Android SDK licenses not accepted yet (run with -AcceptLicenses)" }
    if ($missing.Count -gt 0) { Warn "SDK packages a build would install: $($missing -join ', ')" } else { Ok "SDK packages installed" }
}

if (-not $CheckOnly) {
    if ($AcceptLicenses) {
        Log "Accepting Android SDK licenses (-AcceptLicenses)"
        $yes = (1..30 | ForEach-Object { 'y' }) -join "`n"
        $yes | & $SdkManager "--sdk_root=$Sdk" --licenses | Out-Null
    } elseif (-not $licensed) {
        Fail ("The Android SDK licenses haven't been accepted on this computer yet.`n" +
            "       Read and accept them with:  `"$SdkManager`" --sdk_root=`"$Sdk`" --licenses`n" +
            "       or run this script again with -AcceptLicenses to accept them all.")
    }
    if ($missing.Count -gt 0) {
        Log "Installing SDK packages: $($missing -join ', ')"
        Run $SdkManager (@("--sdk_root=$Sdk") + $missing)
    } else {
        Ok "SDK packages already installed"
    }
}

# Runs gradlew, mirroring all output to build-logs\. Gradle prints warnings on stderr; with
# 'Stop' PowerShell 5.1 would turn the first one into a fatal error, so this call uses 'Continue'
# and turns every line into plain text before it is shown and logged.
function Invoke-Gradle([string[]]$gradleArgs) {
    $logDir = Join-Path $Root 'build-logs'
    New-Item -ItemType Directory -Path $logDir -Force | Out-Null
    $log = Join-Path $logDir ("build-" + (Get-Date -Format 'yyyyMMdd-HHmmss') + ".log")
    $gradlew = Join-Path $Root 'gradlew.bat'
    if (-not (Test-Path $gradlew)) { Fail "gradlew.bat is missing from $Root. Get a fresh copy of the repository." }
    Log "Running gradlew $($gradleArgs -join ' ')"
    Log "Full log: $log"
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $gradlew @gradleArgs 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath $log
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($code -ne 0) {
        Write-Host ""
        Write-Host "---- Most likely cause (from the log) ----" -ForegroundColor Red
        Select-String -Path $log -Pattern 'What went wrong', 'error:', '^e: ', 'Could not resolve', 'CMake Error', 'SDK location not found', 'License' -Context 0, 2 |
            Select-Object -First 8 | ForEach-Object {
                Write-Host $_.Line -ForegroundColor Red
                $_.Context.PostContext | ForEach-Object { Write-Host $_ -ForegroundColor Red }
            }
        Fail "The Gradle build failed (exit code $code). The full log is $log"
    }
}

function Write-Apk($apkPath, $outName) {
    New-Item -ItemType Directory -Path (Join-Path $Root 'dist') -Force | Out-Null
    $out = Join-Path $Root "dist\$outName"
    Copy-Item $apkPath $out -Force
    $hash = (Get-FileHash $out -Algorithm SHA256).Hash.ToLower()
    Set-Content -Path "$out.sha256" -Value "$hash  $outName" -Encoding ASCII
    $sizeMb = [math]::Round((Get-Item $out).Length / 1MB, 1)
    Write-Host ""
    Write-Host "APK ready ($sizeMb MB):" -ForegroundColor Green
    Write-Host "  $out" -ForegroundColor Green
    Write-Host "  SHA-256 $hash"
    return $out
}

function Install-Apk($apkPath) {
    $adb = Join-Path $Sdk 'platform-tools\adb.exe'
    if (-not (Test-Path $adb)) { Fail "adb was not found at $adb." }
    cmd /c "`"$adb`" get-state >nul 2>&1"
    if ($LASTEXITCODE -ne 0) { Fail "No phone found by adb. Plug it in with USB debugging on and accept the prompt on the phone." }
    Log "Installing on the connected phone"
    Run $adb @('install', '-r', $apkPath)
}

if ($CheckOnly) {
    Write-Host ""
    Log "Check finished. Nothing was downloaded or built. Run without -CheckOnly to build."
    exit 0
}

# ---- 4. Build ----------------------------------------------------------------
# Forward slashes keep local.properties free of escaping problems.
Set-Content -Path 'local.properties' -Value ("sdk.dir=" + (ConvertTo-PropertiesValue $Sdk)) -Encoding ASCII

$tasks = @()
if ($Clean) { $tasks += 'clean' }
$variant = if ($Release) { 'release' } else { 'debug' }
$cap = if ($Release) { 'Release' } else { 'Debug' }
if (-not $SkipTests) { $tasks += "test${cap}UnitTest" }
$tasks += "assemble$cap"
Invoke-Gradle ($tasks + '--console=plain')

# ---- 5. Output ---------------------------------------------------------------
$outDir = Join-Path $Root "app\build\outputs\apk\$variant"
$apk = Get-ChildItem $outDir -Filter '*.apk' -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $apk) { Fail "Build finished but no APK was found in $outDir." }
$version = 'dev'
$m = Select-String -Path 'app\build.gradle.kts' -Pattern 'versionName\s*=\s*"([^"]+)"' | Select-Object -First 1
if ($m) { $version = $m.Matches[0].Groups[1].Value }
$suffix = $variant
if ($apk.Name -like '*unsigned*') { $suffix = "$variant-unsigned" }
$out = Write-Apk $apk.FullName "NOMAD-OS-$version-$suffix.apk"
if ($suffix -like '*unsigned*') { Warn "This release APK is unsigned, so it can't be installed: add keystore.properties to sign it (see README), or build without -Release." }

if ($Install) {
    if ($suffix -like '*unsigned*') { Fail "An unsigned APK can't be installed. Build debug, or add a release key." }
    Install-Apk $out
} else {
    Write-Host "  Install it: copy it to your phone, or run build.cmd -Install with the phone plugged in."
}
