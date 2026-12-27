#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

GRADLE_VERSION="8.11.1"
CACHE_DIR="${HOME}/.cache/human-brain-bridge"
GRADLE_HOME_DIR="${CACHE_DIR}/gradle-${GRADLE_VERSION}"

if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: Java 17+ is required. Install OpenJDK 17 or 21." >&2
  exit 1
fi
JAVA_MAJOR="$(java -version 2>&1 | sed -n '1s/.*version "\\([0-9]*\\).*/\\1/p')"
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 17 ]]; then
  echo "ERROR: Java 17+ is required; found: $(java -version 2>&1 | head -n 1)" >&2
  exit 1
fi

SDKMANAGER=""
if [[ -n "${ANDROID_HOME:-}" && -x "${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager" ]]; then
  SDKMANAGER="${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager"
elif [[ -n "${ANDROID_SDK_ROOT:-}" && -x "${ANDROID_SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager" ]]; then
  SDKMANAGER="${ANDROID_SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager"
elif command -v sdkmanager >/dev/null 2>&1; then
  SDKMANAGER="$(command -v sdkmanager)"
fi
if [[ -z "$SDKMANAGER" ]]; then
  echo "ERROR: Android SDK Command-line Tools not found." >&2
  echo "Install Android SDK command-line tools, then set ANDROID_HOME or ANDROID_SDK_ROOT." >&2
  exit 1
fi

SDK_ROOT="$(dirname "$(dirname "$(dirname "$(dirname "$SDKMANAGER")")")")"
export ANDROID_HOME="${ANDROID_HOME:-$SDK_ROOT}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"

yes | "$SDKMANAGER" --licenses >/dev/null || true
"$SDKMANAGER" "platform-tools" "platforms;android-35" "build-tools;35.0.0"

GRADLE=""
if command -v gradle >/dev/null 2>&1; then
  GRADLE="$(command -v gradle)"
else
  mkdir -p "$CACHE_DIR"
  if [[ ! -x "$GRADLE_HOME_DIR/bin/gradle" ]]; then
    ARCHIVE="${CACHE_DIR}/gradle-${GRADLE_VERSION}-bin.zip"
    echo "Downloading Gradle ${GRADLE_VERSION}…"
    curl -fL "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip" -o "$ARCHIVE"
    unzip -q -o "$ARCHIVE" -d "$CACHE_DIR"
  fi
  GRADLE="$GRADLE_HOME_DIR/bin/gradle"
fi

"$GRADLE" --no-daemon clean test assembleDebug
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -f "$APK" ]]; then
  echo "ERROR: Gradle finished but APK was not found at $APK" >&2
  exit 1
fi
echo
echo "BUILD SUCCESSFUL"
echo "APK: $APK"
