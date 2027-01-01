#!/usr/bin/env bash
set -euo pipefail

# Appcircle custom build script for HUMAN Android.
# Uses a pinned Gradle distribution because this repository currently
# does not include the Gradle Wrapper files.
GRADLE_VERSION="8.11.1"
GRADLE_HOME="/tmp/gradle-${GRADLE_VERSION}"
GRADLE_ZIP="/tmp/gradle-${GRADLE_VERSION}-bin.zip"

if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: Java is not available on the Appcircle build runner."
  exit 1
fi

java -version

if [ ! -x "${GRADLE_HOME}/bin/gradle" ]; then
  curl --fail --location --silent --show-error \
    "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip" \
    --output "${GRADLE_ZIP}"
  unzip -q "${GRADLE_ZIP}" -d /tmp
fi

export PATH="${GRADLE_HOME}/bin:${PATH}"
gradle --version

gradle --no-daemon clean test assembleDebug

APK_PATH="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -s "${APK_PATH}" ]; then
  echo "ERROR: Expected debug APK was not created: ${APK_PATH}"
  find app/build/outputs -maxdepth 5 -type f -print 2>/dev/null || true
  exit 1
fi

echo "BUILD SUCCESS: ${APK_PATH}"
