package com.dskilushang.bpmdskstudio.audio

import android.content.Context

/**
 * Kotlin/JNI boundary for the Android JUCE audio engine.
 * All device and playback operations are owned by native C++.
 */
object AudioBridge {
    init {
        System.loadLibrary("bpmengine")
    }

    external fun nativeInitialize(context: Context): String
    external fun nativeGetEngineVersion(): String
    external fun nativeStartTestTone(): String
    external fun nativeStopTestTone()
    external fun nativeIsAudioRunning(): Boolean
}
