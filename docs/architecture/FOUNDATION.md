# Foundation architecture

## Boundary

Android Compose UI -> Kotlin AudioBridge -> JNI -> native C++ engine boundary.

The current native library is deliberately only a bridge-validation stub. It exposes an engine version and an atomic master-gain parameter. It does not open an audio device or play audio.

## JUCE integration gate

The product decision is JUCE for the shared C++ audio engine. Do not revive the experimental Oboe engine as the production implementation.

JUCE's current CMake documentation states that Android targets are not supported by its CMake API. Android integration must therefore use a supported JUCE Android project/export workflow, or a separately verified Android-native integration. Do not assume that desktop JUCE CMake instructions can be applied unchanged to Android.

Before adding playback, prove a minimal JUCE Android build in CI and on a physical Android device. Only then define the stable JNI API for decks, mixer, transport and metering.

## Real-time invariants

- Decode and prepare PCM on worker threads.
- Audio callback performs bounded, predictable work only.
- No file I/O, decoding, blocking mutexes, UI calls or unbounded allocation in the callback.
- Deck state changes are transferred to the audio thread using a tested lock-free or bounded command mechanism.
- PCM format is explicit: sample rate, channel count, sample representation and interleaving.
- Device sample-rate changes and stream errors have defined recovery paths.

## Current milestone

Android application shell and JNI boundary validation only. No audio playback is claimed.
