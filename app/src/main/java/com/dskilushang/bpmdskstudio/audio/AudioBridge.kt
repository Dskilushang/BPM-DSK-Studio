package com.dskilushang.bpmdskstudio.audio

import android.content.Context
import com.rmsl.juce.Java as JuceJava
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal

/**
 * Single JNI boundary for the JUCE engine and both playback decks.
 * Audio decoding and mixing are owned by native C++.
 */
object AudioBridge {
    private var juceSubsystemInitialized = false

    init {
        DiagnosticJournal.write("INFO", "Chargement de la bibliothèque native bpmengine.")
        System.loadLibrary("bpmengine")
        DiagnosticJournal.write("INFO", "Bibliothèque native bpmengine chargée.")
    }

    /**
     * JUCE's Android JNI classes must be registered before any other JUCE API
     * is used. The Java entry point is registered by JUCE's JNI_OnLoad.
     */
    @Synchronized
    fun initializeEngine(context: Context): String {
        if (!juceSubsystemInitialized) {
            DiagnosticJournal.write("INFO", "Initialisation des classes JNI JUCE : début.")
            JuceJava.initialiseJUCE(context.applicationContext)
            juceSubsystemInitialized = true
            DiagnosticJournal.write("INFO", "Initialisation des classes JNI JUCE : terminée.")
        }
        DiagnosticJournal.write("INFO", "Appel de nativeInitialize : début.")
        val result = nativeInitialize()
        DiagnosticJournal.write("INFO", "Retour nativeInitialize : $result")
        return result
    }

    private external fun nativeInitialize(): String
    external fun nativeGetEngineVersion(): String
    external fun nativeLoadDeck(deckIndex: Int, filePath: String): String
    external fun nativePlayDeck(deckIndex: Int): String
    external fun nativePauseDeck(deckIndex: Int)
    external fun nativeStopDeck(deckIndex: Int)
    external fun nativeSetCrossfader(value: Float)
    external fun nativeGetDeckPositionSeconds(deckIndex: Int): Double
    external fun nativeGetDeckDurationSeconds(deckIndex: Int): Double
    external fun nativeSeekDeck(deckIndex: Int, positionSeconds: Double)
    external fun nativeIsDeckLoaded(deckIndex: Int): Boolean
    external fun nativeIsDeckPlaying(deckIndex: Int): Boolean
    external fun nativeIsAudioRunning(): Boolean
    external fun nativeShutdown()
}
