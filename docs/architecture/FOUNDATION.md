# Foundation architecture

## Product scope

BPM-DSK Studio Pro is being built as an **Android mobile application only** in this product phase. iOS, Windows and macOS are out of scope. No PC software or parallel desktop build is planned.

## Android application boundary

Android Compose UI -> Kotlin AudioBridge -> JNI -> native C++ engine.

The current native library is a bridge-validation stub. It exposes an engine version and an atomic master-gain parameter. It does not open an audio device or play audio.

## JUCE engine decision

The approved audio engine is JUCE in C++, pinned to **JUCE 9.0.6** for the first integration. Keep Android-specific build and lifecycle decisions explicit; do not infer Android support from a desktop JUCE build.

Official references:
- Android exporter workflow: https://juce.com/tutorials/tutorial_android_studio/
- JUCE CMake API: https://github.com/juce-framework/JUCE/blob/9.0.6/docs/CMake%20API.md
- JUCE release: https://github.com/juce-framework/JUCE/releases/tag/9.0.6

JUCE's documented CMake project API does not currently provide Android application targets. The documented Android route uses the Projucer Android exporter to generate an Android Studio project. The product app already uses Kotlin/Compose, so integration must prove that a JUCE native library can be built and packaged into this existing Android host. The native library build route must be validated with the pinned JUCE release before adding playback features.

For a custom Android host loading a JUCE native library, initialize JUCE before invoking JUCE APIs. Use the Android initialization helper/API supplied by the pinned JUCE release and validate the Java/JNI startup sequence against its generated Android project. Ensure any additional native-attached threads follow JUCE's Android thread initialization requirements.

JUCE's Android audio-device module can use Oboe as its backend. This is JUCE-managed platform audio I/O, not the removed custom Oboe engine.

## First JUCE Android milestone

Build and package a minimal JUCE-backed native library into the existing Android app. Its only audio function is a controlled test signal with start/stop and output-device lifecycle handling.

Acceptance criteria:
1. The Android APK builds from the repository's pinned JUCE source.
2. The app loads the JUCE native library and initializes JUCE before any JUCE API call.
3. The app opens Android audio output through JUCE and produces a controlled test tone.
4. Stop closes the audio device cleanly; repeated start/stop does not leak streams or crash.
5. Audio state is exposed to Kotlin without blocking the real-time callback.
6. CI builds the APK and runs native/unit checks.

Do not add Deck A/B, decoding, EQ, sampler, mixer or crossfader until this milestone passes on CI and a physical Android device.

## Real-time invariants

- Decode and prepare PCM on worker threads.
- The audio callback performs bounded, predictable work only.
- No file I/O, decoding, blocking mutexes, UI calls or unbounded allocation in the callback.
- Transfer deck-state changes to the audio thread using a tested lock-free or bounded command mechanism.
- Define sample rate, channel count, sample representation and interleaving explicitly.
- Define device sample-rate changes and stream-error recovery.

## Current milestone

Android application shell and JNI boundary validation only. No audio playback is claimed.
