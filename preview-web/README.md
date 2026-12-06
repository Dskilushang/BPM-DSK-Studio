# BPM-DSK Studio Pro — Browser Preview

This folder contains a browser-only preview of the current dual-deck interface.

## What can be tested
- Responsive layout on desktop and mobile browsers.
- Loading local audio files into Deck A and Deck B.
- Browser playback, pause, stop, seeking and equal-power crossfader.
- UI states and basic interactions.

## What this does not test
This preview does not run JUCE, JNI, Android audio output, Android foreground services, MIDI hardware or native lifecycle behavior. Browser audio is not a substitute for Android device validation.

## Run locally
Open `index.html` in a modern browser. No build step or dependencies are required.
