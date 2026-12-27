#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

GRADLE_VERSION="8.11.1"
CACHE_DIR="${HOME}/.cache/human-brain-bridge"
GRADLE_HOME_DIR="${CACHE_DIR}/gradle-${GRADLE_VERSION}"

JAVA_MAJOR="0"
if command -v java >/dev/null 2>&1; then
  JAVA_MAJOR="$(java -version 2>&1 | sed -n '1s/.*version "\\([0-9]*\\).*/\\1/p')"
fi
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 17 ]]; then
  echo "Java 17+ not found; bootstrapping Temurin JDK 21 into the build cache."
  mkdir -p "$CACHE_DIR/jdk21"
  JDK_META="$(curl -fsSL "https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jdk&os=linux&vendor=eclipse")"
  JDK_URL="$(python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["binary"]["package"]["link"])' <<<"$JDK_META")"
  JDK_SHA="$(python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["binary"]["package"]["checksum"])' <<<"$JDK_META")"
  JDK_ARCHIVE="$CACHE_DIR/temurin-jdk21.tar.gz"
  curl -fL "$JDK_URL" -o "$JDK_ARCHIVE"
  echo "$JDK_SHA  $JDK_ARCHIVE" | sha256sum -c -
  tar -xzf "$JDK_ARCHIVE" -C "$CACHE_DIR/jdk21"
  JAVA_HOME="$(find "$CACHE_DIR/jdk21" -mindepth 1 -maxdepth 1 -type d | head -n 1)"
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
fi
JAVA_MAJOR="$(java -version 2>&1 | sed -n '1s/.*version "\\([0-9]*\\).*/\\1/p')"
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 17 ]]; then
  echo "ERROR: Java 17+ bootstrap failed; found: $(java -version 2>&1 | head -n 1)" >&2
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$SDKMANAGER" ]]; then
  echo "Android SDK command-line tools not found; installing into $SDK_ROOT"
  mkdir -p "$SDK_ROOT/cmdline-tools" "$CACHE_DIR"
  TOOLS_ZIP="$CACHE_DIR/commandlinetools-linux-15859902_latest.zip"
  curl -fL "https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip" -o "$TOOLS_ZIP"
  echo "4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583  $TOOLS_ZIP" | sha256sum -c -
  TMP_TOOLS="$CACHE_DIR/cmdline-tools-unpack"
  rm -rf "$TMP_TOOLS"
  mkdir -p "$TMP_TOOLS" "$SDK_ROOT/cmdline-tools/latest"
  unzip -q "$TOOLS_ZIP" -d "$TMP_TOOLS"
  cp -a "$TMP_TOOLS/cmdline-tools/." "$SDK_ROOT/cmdline-tools/latest/"
  rm -rf "$TMP_TOOLS"
fi
export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"

if [[ "$(uname -m)" != "x86_64" ]]; then
  echo "WARNING: This environment is $(uname -m). Google Android Linux build-tools may require x86_64 binaries."
  echo "The script will try the build, but ARM64 host compatibility is not guaranteed."
fi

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
