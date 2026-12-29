package com.dskilushang.bpmdskstudio.audio

import android.content.Context
import com.rmsl.juce.Java as JuceJava
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal

/**
 * Single JNI boundary for the JUCE engine, dual decks and central mixer DSP.
 * Audio decoding, EQ and mixing are owned by native C++.
 */
object AudioBridge {
    @Volatile
    private var juceSubsystemInitialized = false

    init {
        DiagnosticJournal.write("INFO", "Chargement de la bibliothèque native bpmengine.")
        System.loadLibrary("bpmengine")
        DiagnosticJournal.write("INFO", "Bibliothèque native bpmengine chargée.")
    }

    fun isSubsystemInitialized(): Boolean = juceSubsystemInitialized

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
    external fun nativeCueDeck(deckIndex: Int): Double
    external fun nativeCupDeck(deckIndex: Int): String
    external fun nativeGetDeckCueSeconds(deckIndex: Int): Double

    external fun nativeSetCrossfader(value: Float)
    external fun nativeGetCrossfader(): Float
    external fun nativeSetCrossfaderCurve(curveMode: Int)
    external fun nativeGetCrossfaderCurve(): Int
    external fun nativeStartAutoFade(direction: Int, durationSeconds: Float, curveMode: Int)
    external fun nativeCancelAutoFade()
    external fun nativeTriggerAutoFade(targetValue: Float, durationSeconds: Float)
    external fun nativeIsAutoFadeActive(): Boolean
    external fun nativeGetAutoFadeProgress(): Float
    external fun nativeGetDeckFadeGain(deckIndex: Int): Float

    external fun nativeSetDeckVolume(deckIndex: Int, volume: Float)
    external fun nativeSetDeckGainDb(deckIndex: Int, gainDb: Float)
    external fun nativeSetMasterVolume(volume: Float)
    external fun nativeSetDeckEq(deckIndex: Int, band: Int, gainDb: Float)

    external fun nativeGetDeckLevel(deckIndex: Int): Float
    external fun nativeGetDeckPreEqPeak(deckIndex: Int): Float
    external fun nativeGetDeckPreFaderPeak(deckIndex: Int): Float
    external fun nativeGetSampleMixLevel(): Float
    external fun nativeGetMasterPreLimiterPeak(): Float
    external fun nativeGetMasterLevel(): Float
    external fun nativeGetMasterLimiterGainReductionDb(): Float
    external fun nativeGetDeckGainDb(deckIndex: Int): Float
    external fun nativeGetDeckEqDb(deckIndex: Int, band: Int): Float
    external fun nativeGetDspNonFiniteCount(): Long
    external fun nativeGetDspClipCount(): Long

    // Real DJ Extensions: Pitch, Bend, Master Tempo, Detected BPM, Hot Cues, Loops, AGC, PFL, REC
    external fun nativeSetDeckPitchEnabled(deckIndex: Int, enabled: Boolean)
    external fun nativeSetDeckPitchPercent(deckIndex: Int, percent: Float)
    external fun nativeSetDeckPitchBendPercent(deckIndex: Int, bendPercent: Float)
    external fun nativeSetDeckMasterTempoEnabled(deckIndex: Int, enabled: Boolean)
    external fun nativeSetDeckBpmOverride(deckIndex: Int, bpm: Double)
    external fun nativeGetDeckDetectedBpm(deckIndex: Int): Double
    external fun nativeGetDeckEffectiveBpm(deckIndex: Int): Double
    external fun nativeGetDeckEffectiveSpeedRatio(deckIndex: Int): Double
    external fun nativeGetDeckFirstBeatSeconds(deckIndex: Int): Double
    external fun nativeGetDeckBpmConfidence(deckIndex: Int): Double
    external fun nativeGetDeckBeatPhase(deckIndex: Int): Double
    external fun nativeGetDeckPhaseErrorBeats(deckIndex: Int): Double
    external fun nativeGetDeckPhaseErrorMs(deckIndex: Int): Double
    external fun nativeSetMasterDeck(deckIndex: Int)
    external fun nativeGetMasterDeck(): Int
    external fun nativeSetSyncSafetyLimits(minRatio: Float, maxRatio: Float)
    external fun nativeEnableDeckSync(slaveDeckIndex: Int, beatAlign: Boolean, allowHalfDouble: Boolean): Boolean
    external fun nativeDisableDeckSync(deckIndex: Int)
    external fun nativeIsDeckSyncLocked(deckIndex: Int): Boolean
    external fun nativeGetDeckSyncMultiplier(deckIndex: Int): Double

    external fun nativeTriggerDeckHotCue(deckIndex: Int, slot: Int): Double
    external fun nativeClearDeckHotCue(deckIndex: Int, slot: Int)
    external fun nativeGetDeckHotCueSeconds(deckIndex: Int, slot: Int): Double

    external fun nativeSetDeckLoopIn(deckIndex: Int): Double
    external fun nativeSetDeckLoopOut(deckIndex: Int): Double
    external fun nativeToggleDeckLoop(deckIndex: Int, autoLoopSeconds: Double): Boolean
    external fun nativeClearDeckLoop(deckIndex: Int)
    external fun nativeIsDeckLoopActive(deckIndex: Int): Boolean
    external fun nativeGetDeckLoopInSeconds(deckIndex: Int): Double
    external fun nativeGetDeckLoopOutSeconds(deckIndex: Int): Double

    external fun nativeSetMasterAgcEnabled(enabled: Boolean)
    external fun nativeIsMasterAgcEnabled(): Boolean
    external fun nativeSetDeckPflEnabled(deckIndex: Int, enabled: Boolean)
    external fun nativeSetSamplePflEnabled(enabled: Boolean)

    external fun nativeStartRecording(filePath: String): String
    external fun nativeStopRecording()
    external fun nativeIsRecording(): Boolean
    external fun nativeGetRecordingDurationSeconds(): Double

    external fun nativeLoadSamplePadBytes(padIndex: Int, encodedBytes: ByteArray): String
    external fun nativeUnloadSamplePad(padIndex: Int)
    external fun nativeTriggerSamplePad(padIndex: Int): String
    external fun nativeReleaseSamplePad(padIndex: Int)
    external fun nativeStopSamplePad(padIndex: Int)
    external fun nativeStopAllSamplePads()
    external fun nativeSetSamplePadVolume(padIndex: Int, volume: Float)
    external fun nativeSetSamplePadMode(padIndex: Int, mode: Int)
    external fun nativeIsSamplePadLoaded(padIndex: Int): Boolean
    external fun nativeIsSamplePadPlaying(padIndex: Int): Boolean
    external fun nativeGetSamplePadsPlayingMask(): Int
    external fun nativeGetSamplePadDurationSeconds(padIndex: Int): Double

    external fun nativeGetDeckPositionSeconds(deckIndex: Int): Double
    external fun nativeGetDeckDurationSeconds(deckIndex: Int): Double
    external fun nativeSeekDeck(deckIndex: Int, positionSeconds: Double)
    external fun nativeIsDeckLoaded(deckIndex: Int): Boolean
    external fun nativeIsDeckPlaying(deckIndex: Int): Boolean
    external fun nativeIsAudioRunning(): Boolean
    external fun nativeShutdown()
}
