# BPM-DSK Studio Pro

Cross-platform DJ playback and mixing application.

## Approved product architecture

- Native user interface on Android, iOS, Windows and macOS.
- Shared C++ audio engine based on JUCE.
- MIDI and external controllers are planned for a later phase.
- Real-time audio callbacks must never perform disk I/O, decoding, blocking locks, memory-heavy work or UI calls.

## Foundation rebuild status

This branch replaces the unstable Android experiment with a clean Android application shell and a small, explicit Kotlin/JNI boundary.

**Audio playback is not implemented in this milestone.** The old Oboe engine was removed rather than carried forward because its synchronization, lifecycle and PCM format contracts were not reliable enough for a production foundation.

The next engineering milestone is to integrate JUCE using a supported Android build path, then validate the native engine before adding deck and mixer features.

## Milestones

1. Android shell and JNI contract.
2. JUCE engine integration and Android build validation.
3. Stereo PCM decode and worker-thread preloading.
4. Deck A/B, mixer, EQ, Cue/CUP, loops and crossfader.
5. Automated tests, device tests and long-duration stability.
6. Native UI and packaging for iOS, Windows and macOS.

## CI build

The GitHub Actions workflow builds the Android debug APK and runs unit tests with Java 17, Gradle 8.4, Android SDK 34, NDK 26.1.10909125 and CMake 3.22.1.
