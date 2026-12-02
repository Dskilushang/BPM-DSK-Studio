# BPM-DSK Studio Pro

**Product scope: Android mobile application only.**

The current product phase targets Android phones and tablets. iOS, Windows and macOS applications are out of scope. No PC software or parallel desktop build is planned.

## Approved Android architecture

- Android UI: Kotlin + Jetpack Compose.
- Audio engine: JUCE 9.0.6 in C++.
- UI/native boundary: Kotlin AudioBridge + JNI.
- Android audio I/O: JUCE Android audio backend with its bundled Oboe integration.
- MIDI and external controllers: later phase; keep the engine extensible without implementing controller support yet.
- Real-time audio callbacks must never perform disk I/O, decoding, blocking locks, unbounded allocation or UI calls.

## Current implementation

- Android Compose application shell.
- Kotlin/JNI bridge.
- JUCE 9.0.6 fetched at native CMake configure time.
- JUCE core, events, audio basics and audio devices modules linked into `bpmengine`.
- JUCE Android initialization through `juce::Thread::initialiseJUCE`.
- Native 440 Hz test-tone source with start/stop controls.

The JUCE test-tone implementation is committed to `main`. It must pass the Android CI build and be exercised on a physical Android device before it is treated as validated. No Deck A/B or DJ playback workflow is implemented yet.

## Android milestones

1. Android application shell and JNI contract — complete.
2. JUCE Android integration and native initialization — implemented; build validation in progress.
3. Audio output test signal; repeated start/stop and lifecycle validation on a physical Android device.
4. Stereo decoding and worker-thread preloading.
5. Deck A/B, mixer, EQ, Cue/CUP, loops and crossfader.
6. Recording, MIDI/controller integration, automated tests and long-duration stability.

Do not add Deck A/B, decoding, EQ, sampler, mixer or crossfader until the JUCE audio-output milestone passes on CI and a physical Android device.

## CI build

The GitHub Actions workflow builds the Android debug APK and runs unit tests with Java 17, Gradle 8.4, Android SDK 34, NDK 26.1.10909125 and CMake 3.22.1.
