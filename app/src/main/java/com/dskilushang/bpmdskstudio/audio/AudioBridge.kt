package com.dskilushang.bpmdskstudio.audio

/**
 * Explicit Kotlin/JNI boundary. Keep platform UI independent of native internals.
 * Audio lifecycle and playback commands will be added with the JUCE engine contract.
 */
object AudioBridge {
    init {
        System.loadLibrary("bpmengine")
    }

    external fun nativeGetEngineVersion(): String
    external fun nativeSetMasterGain(gain: Float)
    external fun nativeGetMasterGain(): Float
}
