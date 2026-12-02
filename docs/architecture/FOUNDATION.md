# Foundation architecture

## Boundary

Android Compose UI -> Kotlin AudioBridge -> JNI -> native C++ engine.

The current native library is deliberately only a bridge-validation stub. It exposes an engine version and an atomic master-gain parameter. It does not open an audio device or play audio.

## JUCE engine decision

The product decision is JUCE in C++ for the shared audio engine. Pin the first integration to **JUCE 9.0.6** rather than tracking a moving branch. Update that pin only through a deliberate dependency upgrade and a complete platform build.

Official JUCE references:
- Android exporter workflow: https://juce.com/tutorials/tutorial_android_studio/
- JUCE CMake API and its supported project types: https://github.com/juce-framework/JUCE/blob/9.0.6/docs/CMake%20API.md
- JUCE Android initialization API: https://github.com/juce-framework/JUCE/blob/9.0.6/modules/juce_core/threads/juce_Thread.h
- JUCE release history: https://github.com/juce-framework/JUCE/releases/tag/9.0.6

JUCE's documented CMake project API does not currently support Android application targets. The Android exporter in Projucer is the official Android project-generation path. A Kotlin/Compose host can still load a JUCE-built native library, but the library build and Android packaging must be validated as a distinct integration step; desktop CMake success is not evidence of Android compatibility.

For a non-JUCE Android host that loads a JUCE native library, JUCE requires Android initialization before JUCE APIs are used. The JUCE API documents `juce::Thread::initialiseJUCE(JNIEnv*, Context)`; its Java helper is available in Projucer-generated Android projects. For a custom host, the matching JNI helper must be included and initialization must be performed at application startup. Calls into JUCE from additional native-attached Java threads must follow JUCE's thread initialization requirements.

JUCE's Android audio-device module can use Oboe as its backend. This is JUCE-managed platform audio I/O, not a return to the removed custom Oboe engine.

## First JUCE integration milestone

Build and package a minimal JUCE-backed native library into the existing Android app. Its only audio function at this milestone is a controlled test signal with start/stop and output-device lifecycle handling.

Acceptance criteria:
1. The Android APK builds from the repository's pinned JUCE source.
2. The app loads the JUCE native library and initializes JUCE before any JUCE API call.
3. The app opens the Android output device through JUCE and produces a controlled test tone.
4. Stop closes the audio device cleanly; repeated start/stop does not leak streams or crash.
5. Audio state is observable by the Kotlin UI without polling or blocking the audio callback.
6. CI builds the APK and runs native/unit checks before an APK is published.

Do not add Deck A/B, decoding, EQ, sampler, mixer or crossfader until this audio-device milestone passes on CI and a physical Android device.

## Real-time invariants

- Decode and prepare PCM on worker threads.
- Audio callback performs bounded, predictable work only.
- No file I/O, decoding, blocking mutexes, UI calls or unbounded allocation in the callback.
- Deck state changes are transferred to the audio thread using a tested lock-free or bounded command mechanism.
- PCM format is explicit: sample rate, channel count, sample representation and interleaving.
- Device sample-rate changes and stream errors have defined recovery paths.

## Current milestone

Android application shell and JNI boundary validation only. No audio playback is claimed.
