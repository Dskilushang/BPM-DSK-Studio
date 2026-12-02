package com.dskilushang.bpmdskstudio.audio

import android.content.Context

/**
 * Single JNI boundary for the JUCE engine and both playback decks.
 * Audio decoding and mixing are owned by native C++.
 */
object AudioBridge {
    init {
        System.loadLibrary("bpmengine")
    }

    external fun nativeInitialize(context: Context): String
    external fun nativeGetEngineVersion(): String
    external fun nativeLoadDeck(deckIndex: Int, filePath: String): String
    external fun nativePlayDeck(deckIndex: Int): String
    external fun nativePauseDeck(deckIndex: Int)
    external fun nativeStopDeck(deckIndex: Int)
    external fun nativeSetCrossfader(value: Float)
    external fun nativeIsDeckLoaded(deckIndex: Int): Boolean
    external fun nativeIsDeckPlaying(deckIndex: Int): Boolean
    external fun nativeIsAudioRunning(): Boolean
    external fun nativeShutdown()
}
