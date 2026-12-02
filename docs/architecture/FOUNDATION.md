# Foundation architecture

## Product scope

BPM-DSK Studio Pro is an **Android mobile application only** in this product phase. iOS, Windows and macOS are out of scope.

## Android application boundary

Android Compose UI -> Kotlin AudioBridge -> JNI -> JUCE C++ audio engine.

## JUCE version and build

The project pins JUCE 9.0.6 through CMake FetchContent. The Android native library links:
- `juce_core`
- `juce_events`
- `juce_audio_basics`
- `juce_audio_formats`
- `juce_audio_devices`

The existing Android Gradle/CMake application hosts the JUCE modules in `bpmengine`. JUCE's Android audio backend is used for device output; JUCE's bundled Oboe integration is a backend detail, not a separate custom audio engine.

## Current dual-deck implementation

The native engine now contains:
- One JUCE AudioDeviceManager and one shared audio output callback.
- Deck A and Deck B, each backed by its own AudioTransportSource.
- JUCE AudioFormatManager with basic audio format readers.
- Worker-thread read-ahead buffering for each transport source.
- A shared stereo mixer and equal-power crossfader.
- JNI operations to load, play, pause and stop either deck and update the crossfader.
- Android Storage Access Framework selection; Kotlin copies the selected document to app cache before passing its path to native C++.
- Native shutdown when the activity stops.

The current interface is an engineering transport surface, not the finished DJ interface. It does not yet provide waveform display, BPM analysis, beat grid, pitch control, cue points, loops, EQ, master/cue routing, recording or MIDI.

## Audio callback invariants

- The callback mixes only already-prepared deck buffers.
- The callback does not access the filesystem, decode files, call the UI or take the application lifecycle mutex.
- Deck file readers use JUCE transport read-ahead buffering.
- Crossfader state is transferred as an atomic scalar.
- Device lifecycle and deck loading are controlled outside the audio callback.

## Required validation gates

1. Android CI compiles the JUCE modules and packages the APK.
2. A physical Android device loads common MP3/WAV files into both decks.
3. Deck A and Deck B play individually through one shared audio output.
4. Both decks can play simultaneously without stream contention.
5. Crossfader moves continuously from A-only to B-only.
6. Pause retains position; Stop returns the deck to the beginning.
7. Repeated load/play/pause/stop and activity background/foreground cycles do not crash or leak audio devices.
8. Playback remains stable for a sustained test session.

## Next engineering phases

After the two-deck transport and mixer pass CI and physical-device validation:
1. Per-deck gain and master gain.
2. Waveform/position display and accurate transport state.
3. BPM detection, beat grid and pitch.
4. Cue points, loops and sync.
5. EQ, filters, master/cue routing and recording.
6. MIDI and external controller support.

## Current status

Dual-deck playback code and the Android transport interface have been committed to `main`. Compilation and physical-device playback are not considered passed until CI and on-device checks are complete.
