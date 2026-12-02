# Foundation architecture

## Product scope

BPM-DSK Studio Pro is being built as an **Android mobile application only** in this product phase. iOS, Windows and macOS are out of scope. No PC software or parallel desktop build is planned.

## Android application boundary

Android Compose UI -> Kotlin AudioBridge -> JNI -> JUCE C++ audio engine.

## JUCE version and build

The project pins **JUCE 9.0.6** using CMake FetchContent. The Android native target links the JUCE modules:
- `juce_core`
- `juce_events`
- `juce_audio_basics`
- `juce_audio_devices`

The JUCE CMake API documentation states that JUCE application target helpers do not currently support Android. This project therefore uses its existing Android Gradle/CMake host and links JUCE module targets into its own Android shared library; it does not call `juce_add_gui_app` or create a separate JUCE desktop/mobile application target. JUCE's module CMake support contains Android-specific handling for NDK system libraries and the bundled Oboe subdirectory.

References:
- JUCE 9.0.6 release: https://github.com/juce-framework/JUCE/releases/tag/9.0.6
- JUCE CMake API: https://github.com/juce-framework/JUCE/blob/9.0.6/docs/CMake%20API.md
- JUCE Android thread initialization API: https://github.com/juce-framework/JUCE/blob/9.0.6/modules/juce_core/threads/juce_Thread.h
- JUCE audio devices module: https://github.com/juce-framework/JUCE/blob/9.0.6/modules/juce_audio_devices/juce_audio_devices.h

## Android initialization and audio test

The Kotlin host passes its Android Context through JNI. Native code calls `juce::Thread::initialiseJUCE(JNIEnv*, Context)` before using JUCE APIs.

The first native audio implementation:
- Creates a JUCE AudioDeviceManager with zero input channels and two output channels.
- Uses JUCE's Android audio backend (Oboe is enabled by default in JUCE 9.0.6).
- Uses an AudioSourcePlayer to feed a 440 Hz sine-wave test signal.
- Exposes start, stop and running-state commands through AudioBridge.
- Stops the test signal when the Android activity enters the stopped state.

This is a test-tone milestone only. It is not yet a DJ player, Deck A/B implementation, decoder or mixer.

## Acceptance criteria

1. Android APK compiles with the pinned JUCE source.
2. App loads the JUCE native library and initializes JUCE before using JUCE APIs.
3. App opens Android audio output and produces the 440 Hz test tone.
4. Repeated start/stop closes and reopens the output device without leaks or crashes.
5. The callback performs bounded work and takes no application mutex.
6. CI builds the APK and runs unit tests.
7. Physical-device testing confirms output through the phone speaker and a wired/Bluetooth output where supported.

## Real-time invariants

- Decode and prepare PCM on worker threads.
- The audio callback performs bounded, predictable work only.
- No file I/O, decoding, blocking mutexes, UI calls or unbounded allocation in the callback.
- Transfer deck-state changes to the audio thread using a tested lock-free or bounded command mechanism.
- Define sample rate, channel count, sample representation and interleaving explicitly.
- Define device sample-rate changes and stream-error recovery.

## Current milestone

JUCE Android test-tone integration is committed to `main`. CI compilation and physical-device playback validation are the next acceptance gates. No audio playback success is claimed until both are confirmed.
