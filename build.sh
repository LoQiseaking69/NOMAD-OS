#!/usr/bin/env bash
# NOMAD OS build script for macOS and Linux.
#
# Sets up everything a debug build needs, then builds the APK:
#   1. Finds a JDK 17+ (or downloads a portable Temurin 17 into .tools/).
#   2. Finds the Android SDK (or downloads Google's command-line tools).
#   3. Installs platform-tools, Android 35 and build-tools 35.0.0.
#   4. Writes local.properties, runs the unit tests, then builds the APK.
#   5. Copies the APK to dist/ (and installs it with adb if asked).
#
# Usage: ./build.sh [--accept-licenses] [--check] [--clean] [--install] [--release] [--skip-tests]
#   --accept-licenses  accept the Android SDK licenses (needed once per computer)
#   --check            only report what is installed and what a build would download
#   --clean            run gradle clean first
#   --install          install the APK on a connected device with adb
#   --release          build the release APK (signed if keystore.properties exists)
#   --skip-tests       skip the unit tests
#
# Environment overrides: ANDROID_HOME (SDK location), JAVA_HOME (JDK location).

set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

PLATFORM="android-35"
BUILD_TOOLS="35.0.0"
CMDLINE_TOOLS_BUILD="13114758"
JDK_MAJOR=17

ACCEPT_LICENSES=0
CHECK=0
NEED_GB=6
CLEAN=0
INSTALL=0
RELEASE=0
SKIP_TESTS=0
for arg in "$@"; do
  case "$arg" in
    --accept-licenses) ACCEPT_LICENSES=1 ;;
    --check) CHECK=1 ;;
    --clean) CLEAN=1 ;;
    --install) INSTALL=1 ;;
    --release) RELEASE=1 ;;
    --skip-tests) SKIP_TESTS=1 ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done

log()  { printf '\033[1;36m==>\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31mERROR:\033[0m %s\n' "$*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || fail "'$1' is required but not installed."; }

need curl
need unzip

case "$(uname -s)" in
  Linux)  OS=linux; SDK_OS=linux ;;
  Darwin) OS=mac;   SDK_OS=mac ;;
  *) fail "Unsupported OS $(uname -s). On Windows use build.cmd." ;;
esac
case "$(uname -m)" in
  x86_64|amd64) ARCH=x64 ;;
  arm64|aarch64) ARCH=aarch64 ;;
  *) fail "Unsupported CPU $(uname -m)." ;;
esac

# ---- 0. Preflight --------------------------------------------------------------
free_gb="$(df -Pk "$ROOT" 2>/dev/null | awk 'NR==2 {print int($4/1048576)}')"
if [[ -n "$free_gb" ]]; then
  (( free_gb >= NEED_GB )) || fail "Only $free_gb GB free here. This build needs about $NEED_GB GB (Android SDK, Gradle caches and output)."
  log "$free_gb GB free"
fi

# ---- 1. JDK -----------------------------------------------------------------
java_major() {
  # Prints the major version of the java binary given, or nothing.
  "$1" -version 2>&1 | awk -F'"' '/version/ {print $2; exit}' | awk -F. '{ if ($1 == "1") print $2; else print $1 }'
}

find_jdk() {
  local candidates=()
  [[ -n "${JAVA_HOME:-}" ]] && candidates+=("$JAVA_HOME")
  candidates+=("$ROOT/.tools/jdk")
  if command -v java >/dev/null 2>&1; then
    candidates+=("$(cd "$(dirname "$(readlink -f "$(command -v java)" 2>/dev/null || command -v java)")/.." && pwd)")
  fi
  if [[ "$OS" == mac ]] && [[ -x /usr/libexec/java_home ]]; then
    candidates+=("$(/usr/libexec/java_home -v "$JDK_MAJOR+" 2>/dev/null || true)")
  fi
  for home in "${candidates[@]}"; do
    # Gradle's Android toolchain requires a full JDK, not a JRE-only image.
    # Check javac explicitly because some environments expose java from a
    # runtime-only installation and fail later with JAVA_COMPILER errors.
    [[ -n "$home" && -x "$home/bin/java" && -x "$home/bin/javac" ]] || continue
    local v; v="$(java_major "$home/bin/java")"
    if [[ -n "$v" && "$v" -ge "$JDK_MAJOR" ]]; then echo "$home"; return 0; fi
  done
  return 1
}

if JDK_HOME="$(find_jdk)"; then
  log "Using JDK at $JDK_HOME"
elif (( CHECK )); then
  log "No compiler-capable JDK $JDK_MAJOR+ found; a build would download a portable Temurin $JDK_MAJOR into .tools/jdk"
  JDK_HOME=""
else
  log "No compiler-capable JDK $JDK_MAJOR+ found. Downloading portable Temurin $JDK_MAJOR into .tools/jdk"
  mkdir -p "$ROOT/.tools"
  tmp="$(mktemp -d)"
  curl -fL --retry 3 -o "$tmp/jdk.tar.gz" \
    "https://api.adoptium.net/v3/binary/latest/$JDK_MAJOR/ga/$OS/$ARCH/jdk/hotspot/normal/eclipse"
  mkdir -p "$tmp/x"
  tar -xzf "$tmp/jdk.tar.gz" -C "$tmp/x"
  extracted="$(find "$tmp/x" -mindepth 1 -maxdepth 1 -type d | head -n1)"
  [[ -d "$extracted/Contents/Home" ]] && extracted="$extracted/Contents/Home"
  rm -rf "$ROOT/.tools/jdk"
  mv "$extracted" "$ROOT/.tools/jdk"
  rm -rf "$tmp"
  JDK_HOME="$ROOT/.tools/jdk"
fi
if [[ -n "$JDK_HOME" ]]; then
  export JAVA_HOME="$JDK_HOME"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

# ---- 2. Android SDK ----------------------------------------------------------
sdk_from_local_props() {
  [[ -f local.properties ]] && sed -n 's/^sdk\.dir=//p' local.properties | head -n1 | sed 's/\\:/:/g; s/\\\\/\//g'
}

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sdk_from_local_props || true)}}"
if [[ -z "$SDK" ]]; then
  if [[ "$OS" == mac ]]; then SDK="$HOME/Library/Android/sdk"; else SDK="$HOME/Android/Sdk"; fi
fi
mkdir -p "$SDK"
SDK="$(cd "$SDK" && pwd)"
export ANDROID_HOME="$SDK"
log "Using Android SDK at $SDK"

SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$SDKMANAGER" ]] && (( CHECK )); then
  log "Android command-line tools not installed; a build would download them from Google"
elif [[ ! -x "$SDKMANAGER" ]]; then
  log "Android command-line tools not found. Downloading them from Google"
  tmp="$(mktemp -d)"
  curl -fL --retry 3 -o "$tmp/clt.zip" \
    "https://dl.google.com/android/repository/commandlinetools-$SDK_OS-${CMDLINE_TOOLS_BUILD}_latest.zip"
  unzip -q "$tmp/clt.zip" -d "$tmp/x"
  mkdir -p "$SDK/cmdline-tools"
  rm -rf "$SDK/cmdline-tools/latest"
  mv "$tmp/x/cmdline-tools" "$SDK/cmdline-tools/latest"
  rm -rf "$tmp"
fi

# ---- 3. SDK packages ---------------------------------------------------------
missing=()
[[ -d "$SDK/platform-tools" ]]              || missing+=("platform-tools")
[[ -d "$SDK/platforms/$PLATFORM" ]]         || missing+=("platforms;$PLATFORM")
[[ -d "$SDK/build-tools/$BUILD_TOOLS" ]]    || missing+=("build-tools;$BUILD_TOOLS")
if (( CHECK )); then
  [[ -f "$SDK/licenses/android-sdk-license" ]] && log "SDK licenses accepted" || log "SDK licenses not accepted yet (use --accept-licenses)"
  (( ${#missing[@]} )) && log "SDK packages a build would install: ${missing[*]}" || log "SDK packages installed"
  log "Check finished. Nothing was downloaded or built."
  exit 0
fi
if [[ "$ACCEPT_LICENSES" == 1 ]]; then
  log "Accepting Android SDK licenses (--accept-licenses)"
  yes | "$SDKMANAGER" --sdk_root="$SDK" --licenses >/dev/null || true
elif [[ ! -f "$SDK/licenses/android-sdk-license" ]]; then
  fail "The Android SDK licenses haven't been accepted on this computer yet.
       Read and accept them with:  \"$SDKMANAGER\" --sdk_root=\"$SDK\" --licenses
       or run this script again with --accept-licenses to accept them all."
fi

if (( ${#missing[@]} )); then
  log "Installing SDK packages: ${missing[*]}"
  "$SDKMANAGER" --sdk_root="$SDK" "${missing[@]}"
else
  log "SDK packages already installed"
fi

# Runs gradlew with all output also written to build-logs/, and points at the likely cause on failure.
run_gradle() {
  mkdir -p build-logs
  local logf="build-logs/build-$(date +%Y%m%d-%H%M%S).log"
  log "Running ./gradlew $*"
  log "Full log: $ROOT/$logf"
  set +e
  ./gradlew "$@" 2>&1 | tee "$logf"
  local rc=${PIPESTATUS[0]}
  set -e
  if (( rc != 0 )); then
    printf '\n\033[1;31m---- Most likely cause (from the log) ----\033[0m\n' >&2
    grep -E -A2 "What went wrong|error:|^e: |Could not resolve|CMake Error|SDK location not found" "$logf" | grep -v -- "^--$" | head -20 >&2 || true
    fail "The Gradle build failed (exit code $rc). The full log is $ROOT/$logf"
  fi
}

sha_of() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }

# ---- 4. Build ----------------------------------------------------------------
printf 'sdk.dir=%s\n' "$SDK" > local.properties
chmod +x ./gradlew

tasks=()
(( CLEAN )) && tasks+=(clean)
if (( RELEASE )); then
  (( SKIP_TESTS )) || tasks+=(testReleaseUnitTest)
  tasks+=(assembleRelease)
  VARIANT=release
else
  (( SKIP_TESTS )) || tasks+=(testDebugUnitTest)
  tasks+=(assembleDebug)
  VARIANT=debug
fi
run_gradle "${tasks[@]}" --console=plain

# ---- 5. Output ---------------------------------------------------------------
OUTDIR="app/build/outputs/apk/$VARIANT"
APK="$(ls "$OUTDIR"/*.apk 2>/dev/null | head -n1 || true)"
[[ -n "$APK" && -f "$APK" ]] || fail "Build finished but no APK was found in $OUTDIR."
VERSION="$(sed -n 's/.*versionName *= *"\([^"]*\)".*/\1/p' app/build.gradle.kts | head -n1)"
SUFFIX="$VARIANT"
[[ "$APK" == *unsigned* ]] && SUFFIX="$VARIANT-unsigned"
mkdir -p dist
OUT="dist/NOMAD-OS-${VERSION:-dev}-$SUFFIX.apk"
cp "$APK" "$OUT"
HASH="$(sha_of "$OUT")"
printf '%s  %s\n' "$HASH" "$(basename "$OUT")" > "$OUT.sha256"
log "APK ready: $ROOT/$OUT ($(du -h "$OUT" | cut -f1))"
log "SHA-256 $HASH"
[[ "$SUFFIX" == *unsigned* ]] && log "Release APK is unsigned: add keystore.properties to sign it (see README)."

if (( INSTALL )); then
  [[ "$SUFFIX" == *unsigned* ]] && fail "An unsigned APK can't be installed. Build debug, or add a release key."
  ADB="$SDK/platform-tools/adb"
  "$ADB" get-state >/dev/null 2>&1 || fail "No device found by adb. Connect a phone with USB debugging on."
  log "Installing on device"
  "$ADB" install -r "$OUT"
fi
