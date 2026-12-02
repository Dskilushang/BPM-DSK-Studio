# BPM-DSK Studio Pro

**Product scope: Android mobile application only.**

The current product phase targets Android phones and tablets. iOS, Windows and macOS applications are explicitly out of scope and are not being developed in parallel.

## Approved Android architecture

- Android UI: Kotlin + Jetpack Compose.
- Audio engine: JUCE 9.0.6 in C++.
- UI/native boundary: Kotlin AudioBridge + JNI.
- Android audio I/O: JUCE Android backend (including JUCE-managed Oboe where enabled).
- MIDI and external controllers: later phase; keep the engine architecture extensible without implementing controller support yet.
- Real-time audio callbacks must never perform disk I/O, decoding, blocking locks, unbounded allocation or UI calls.

## Foundation status

The Android application shell and basic Kotlin/JNI bridge are in place. The current native library only exposes engine version and master-gain test functions. **It does not play audio yet.**

The next milestone is a minimal JUCE Android integration that initializes JUCE, opens Android audio output, and plays a controlled test signal with reliable start/stop lifecycle handling.

## Android milestones

1. Android application shell and JNI contract.
2. JUCE Android integration and native initialization.
3. Audio output test signal; repeated start/stop and lifecycle validation on a physical Android device.
4. Stereo decoding and worker-thread preloading.
5. Deck A/B, mixer, EQ, Cue/CUP, loops and crossfader.
6. Recording, MIDI/controller integration, automated tests and long-duration stability.

Do not add Deck A/B, decoding, EQ, sampler, mixer or crossfader until the JUCE audio-output milestone passes on CI and a physical Android device.

## CI build

The GitHub Actions workflow builds the Android debug APK and runs unit tests with Java 17, Gradle 8.4, Android SDK 34, NDK 26.1.10909125 and CMake 3.22.1.
