# Foundation architecture

## Boundary

Android Compose UI -> Kotlin AudioBridge -> JNI -> native C++ engine.

The current native library is deliberately only a bridge-validation stub. It exposes an engine version and an atomic master-gain parameter. It does not open an audio device or play audio.

## JUCE integration decision

The product decision remains JUCE for the shared C++ audio engine.

JUCE's current CMake API documentation says Android targets are not supported by that CMake API. JUCE's official Android workflow uses the Projucer Android exporter to generate an Android Studio project:
- [JUCE Android tutorial](https://juce.com/tutorials/tutorial_android_studio/)
- [JUCE CMake API](https://github.com/juce-framework/JUCE/blob/master/docs/CMake%20API.md)
- [JUCE Projucer project tutorial](https://juce.com/tutorials/tutorial_new_projucer_project/)

Therefore, do not copy desktop JUCE CMake instructions into this Android CMake project and assume they will work. The next milestone is a separate JUCE shared-library prototype generated with the supported Android workflow, then linked into this Kotlin/Compose application through JNI. Validate that exact build and runtime path before replacing the current bridge stub.

JUCE may use Oboe internally as its Android audio-device backend. That is different from preserving the previous custom Oboe engine, which was removed from this foundation because its synchronization, lifecycle and PCM contracts were not reliable enough.

If the JUCE shared library is loaded by a native Kotlin/Java application, verify and implement JUCE's Android Java initialization requirements on every thread that calls JUCE before exposing audio commands to the UI.

## Real-time invariants

- Decode and prepare PCM on worker threads.
- Audio callback performs bounded, predictable work only.
- No file I/O, decoding, blocking mutexes, UI calls or unbounded allocation in the callback.
- Deck state changes are transferred to the audio thread using a tested lock-free or bounded command mechanism.
- PCM format is explicit: sample rate, channel count, sample representation and interleaving.
- Device sample-rate changes and stream errors have defined recovery paths.

## Current milestone

Android application shell and JNI boundary validation only. No audio playback is claimed.
