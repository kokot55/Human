# Build HUMAN on the existing Android Ubuntu/Conduit environment

This is the direct local build path. It does not use Codemagic, Appcircle, Manus, or GitHub Actions.

## Requirements

- Ubuntu/Conduit on the Android device (or another Linux host)
- OpenJDK 17 or 21
- Android SDK Command-line Tools with `sdkmanager`
- Internet for the first download of Gradle 8.11.1 and Android SDK packages

## Build

From the repository root:

```bash
chmod +x scripts/build-android.sh
./scripts/build-android.sh
```

The script installs Android platform 35 and build-tools 35.0.0, runs unit tests and creates:

`app/build/outputs/apk/debug/app-debug.apk`

Copy the APK to Android and install it. This is a debug build, not a Play Store release.

If `sdkmanager` is missing, install the Android SDK Command-line Tools and set `ANDROID_HOME` to the SDK root. The script does not install a second Android IDE or a separate build app.
