# HUMAN × AI Brain Bridge

Native Android application for a fully offline Czech voice assistant.

## Product requirements

- Android 15+ target, ARM64 first; low-memory operation on Redmi 13C 5G.
- Fully offline operation: no cloud APIs, network speech recognition, telemetry, account requirement, or silent cloud fallback.
- Czech offline speech recognition and speech synthesis. Voice gender availability must be verified on the device; the app must not promise a male voice unless one is actually installed and selected.
- Real local LLM inference with GGUF model import through Android Storage Access Framework. Do not bundle large model weights in the APK.
- Bluetooth headset microphone and audio output routing, plus push-to-talk fallback. Headset button support is conditional on Android exposing a compatible media/headset key event.
- Local conversation history and settings.
- Czech UI, dark graphite / electric-blue visual theme.

## Planned screens

1. Privacy and onboarding
2. Conversation
3. Audio device and microphone
4. Local model import and setup
5. Conversation history
6. Settings
7. Diagnostics

## Privacy and offline acceptance criteria

- No network permission unless a documented, user-visible feature strictly requires it. Offline core must function with network disabled.
- No analytics, advertising SDKs, crash upload, remote model endpoint, or hidden network fallback.
- Model files are selected by the user and remain on-device.
- Diagnostics must not transmit data.
- Verify speech recognition and TTS offline on a clean device; Android SpeechRecognizer may use a network service depending on device implementation, so an offline-capable recognizer must be selected and verified rather than assuming the platform API is offline.

## Build

The Android Gradle project and Gradle wrapper will be added in the next source-import commit. GitHub Actions will build a debug APK once `gradlew` and the Android project are present.

## Current repository status

This is the initial project specification and CI bootstrap. It is not an installable app yet. No APK has been built or tested.
