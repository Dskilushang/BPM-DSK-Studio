package com.dskilushang.bpmdskstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Functional Finalization Verification Suite (Priorities 1, 2 & 3):
 * - Priority 1: Mixer native sync (mute & EQ bypass restoration), telemetry propagation,
 *   64-bit RBJ Biquad DSP invariants (28 Hz subsonic HPF, 110 Hz / 1 kHz / 5 kHz EQ, 0 dB neutral),
 *   and transparent stereo envelope peak limiter (unity <= 0.92, clean ceiling <= 0.995).
 * - Priority 2: Crossfader 5-curve continuity & extremes, AutoFade full lifecycle,
 *   two successive commands, manual crossfader override, user stop, and already-at-target guard.
 */
class AudioFinalizationAuditTest {

    // -------------------------------------------------------------------------
    // Priority 1 — Mixer Native State Sync & Telemetry
    // -------------------------------------------------------------------------

    @Test
    fun effectiveNativeValues_respectChannelMutesAndEqBypass() {
        val state = MixerConsoleState(
            deckAVolume = 0.88f,
            deckBVolume = 0.72f,
            masterVolume = 0.91f,
            deckAMuted = true,
            deckBMuted = false,
            masterMuted = true,
            deckAEq = DeckEqState(gainDb = 4.5f, lowDb = 6.0f, midDb = -3.0f, highDb = 2.0f, enabled = false),
            deckBEq = DeckEqState(gainDb = -2.0f, lowDb = 8.0f, midDb = 1.5f, highDb = -4.0f, enabled = true)
        )

        val eff = state.toEffectiveNativeValues()

        // Muted channels must sync as 0f, unmuted must keep fader level
        assertEquals(0f, eff.deckAVolume, 1e-6f)
        assertEquals(0.72f, eff.deckBVolume, 1e-6f)
        assertEquals(0f, eff.masterVolume, 1e-6f)

        // Input trim (GAIN) stays active even when 3-band EQ is bypassed
        assertEquals(4.5f, eff.deckAGainDb, 1e-6f)
        assertEquals(-2.0f, eff.deckBGainDb, 1e-6f)

        // Bypassed Deck A EQ must send flat 0 dB to native engine; active Deck B keeps bands
        assertEquals(0f, eff.deckALowDb, 1e-6f)
        assertEquals(0f, eff.deckAMidDb, 1e-6f)
        assertEquals(0f, eff.deckAHighDb, 1e-6f)
        assertEquals(8.0f, eff.deckBLowDb, 1e-6f)
        assertEquals(1.5f, eff.deckBMidDb, 1e-6f)
        assertEquals(-4.0f, eff.deckBHighDb, 1e-6f)
    }

    @Test
    fun telemetryState_updatesRealPreFaderSampleAndLimiterTelemetrySafely() {
        val telemetry = StudioTelemetryState()
        telemetry.updateLevels(
            levelA = 0.65f,
            levelB = 0.42f,
            master = 0.89f,
            preFaderPeakA = 0.96f,
            preFaderPeakB = 0.38f,
            sampleLevel = 0.54f,
            limiterGrDb = -2.4f
        )

        assertEquals(0.65f, telemetry.deckALevel, 1e-5f)
        assertEquals(0.42f, telemetry.deckBLevel, 1e-5f)
        assertEquals(0.89f, telemetry.masterLevel, 1e-5f)
        assertEquals(0.96f, telemetry.deckAPreFaderPeak, 1e-5f)
        assertEquals(0.38f, telemetry.deckBPreFaderPeak, 1e-5f)
        assertEquals(0.54f, telemetry.sampleMixLevel, 1e-5f)
        assertEquals(-2.4f, telemetry.masterLimiterGrDb, 1e-5f)

        // Non-finite and out-of-range values must clamp cleanly without poisoning UI state
        telemetry.updateLevels(
            levelA = Float.NaN,
            levelB = Float.POSITIVE_INFINITY,
            master = -1f,
            preFaderPeakA = 12.0f,
            preFaderPeakB = Float.NEGATIVE_INFINITY,
            sampleLevel = Float.NaN,
            limiterGrDb = Float.NaN
        )
        assertEquals(0f, telemetry.deckALevel, 1e-5f)
        assertEquals(0f, telemetry.deckBLevel, 1e-5f)
        assertEquals(0f, telemetry.masterLevel, 1e-5f)
        assertEquals(8f, telemetry.deckAPreFaderPeak, 1e-5f)
        assertEquals(0f, telemetry.deckBPreFaderPeak, 1e-5f)
        assertEquals(0f, telemetry.sampleMixLevel, 1e-5f)
        assertEquals(0f, telemetry.masterLimiterGrDb, 1e-5f)
    }

    // -------------------------------------------------------------------------
    // Priority 1 — 64-bit RBJ Biquad & Envelope Peak Limiter DSP Verification
    // -------------------------------------------------------------------------

    private data class Biquad64Ref(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private fun makeHighPass64(sampleRate: Double, fc: Double, q: Double): Biquad64Ref {
        val w0 = 2.0 * PI * fc / sampleRate
        val cosw = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        val b0 = ((1.0 + cosw) * 0.5) / a0
        return Biquad64Ref(
            b0 = b0,
            b1 = (-(1.0 + cosw)) / a0,
            b2 = b0,
            a1 = (-2.0 * cosw) / a0,
            a2 = (1.0 - alpha) / a0
        )
    }

    private fun makeLowShelf64(sampleRate: Double, fc: Double, q: Double, gainDb: Double): Biquad64Ref {
        if (abs(gainDb) < 0.05) return Biquad64Ref(1.0, 0.0, 0.0, 0.0, 0.0)
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sampleRate
        val cosw = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * cosw + twoSqrtAAlpha
        return Biquad64Ref(
            b0 = (a * ((a + 1.0) - (a - 1.0) * cosw + twoSqrtAAlpha)) / a0,
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosw)) / a0,
            b2 = (a * ((a + 1.0) - (a - 1.0) * cosw - twoSqrtAAlpha)) / a0,
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosw)) / a0,
            a2 = ((a + 1.0) + (a - 1.0) * cosw - twoSqrtAAlpha) / a0
        )
    }

    @Test
    fun dspChain_28HzSubsonicHpfRemovesDcBefore110HzLowBoost() {
        val sr = 48000.0
        val butterworthQ = 0.7071067811865476
        val hpf = makeHighPass64(sr, 28.0, butterworthQ)
        val lowBoost = makeLowShelf64(sr, 110.0, butterworthQ, 12.0)

        // Feed a 0.25 DC offset + 80 Hz sine wave (simulates track with DC bias under +12 dB LOW)
        var steadySum = 0.0
        var steadyPeak = 0.0
        val totalSamples = 24000
        val measureStart = 12000
        for (i in 0 until totalSamples) {
            val x = 0.25 + 0.20 * sin(2.0 * PI * 80.0 * i / sr)
            val y = lowBoost.process(hpf.process(x))
            if (i >= measureStart) {
                steadySum += y
                steadyPeak = max(steadyPeak, abs(y))
            }
        }
        val steadyDc = abs(steadySum / (totalSamples - measureStart))
        assertTrue("28 Hz HPF must strip DC offset even with +12 dB LOW boost (dc=$steadyDc)", steadyDc < 0.002)
        assertTrue("80 Hz bass must receive strong clean boost (peak=$steadyPeak)", steadyPeak > 0.55)
    }

    @Test
    fun dspChain_eqAtZeroDbIsBitExactUnity() {
        val sr = 48000.0
        val low = makeLowShelf64(sr, 110.0, 0.7071067811865476, 0.0)
        for (i in 0 until 256) {
            val x = 0.65 * sin(2.0 * PI * 440.0 * i / sr)
            val y = low.process(x)
            assertEquals("0 dB EQ must be exact unity pass-through", x, y, 1e-12)
        }
    }

    @Test
    fun dspChain_stereoPeakLimiterIsUnityAtNominalAndPreventsClippingAtMaxGain() {
        val sr = 48000.0
        val threshold = 0.92f
        val ceiling = 0.985f
        val attackCoeff = (1.0 - exp(-1.0 / (0.00025 * sr))).toFloat()
        val releaseCoeff = (1.0 - exp(-1.0 / (0.095 * sr))).toFloat()
        val holdSamples = (0.008 * sr).toInt()

        var env = 0f
        var gain = 1f
        var hold = 0

        fun limit(sample: Float): Float {
            val peak = abs(sample)
            if (peak > env) {
                env += attackCoeff * (peak - env)
                hold = holdSamples
            } else if (hold > 0) {
                hold--
            } else {
                env += releaseCoeff * (peak - env)
            }
            val targetGain = if (env > threshold) ceiling / max(env, ceiling) else 1f
            val instantReq = if (peak > ceiling) ceiling / peak else 1f
            val desired = min(targetGain, instantReq)
            gain = if (desired < gain) desired else gain + releaseCoeff * (desired - gain)
            return (sample * gain).coerceIn(-0.995f, 0.995f)
        }

        // 1. Nominal level (0.75 peak <= 0.92 threshold): MUST have 100% unity gain (no volume reduction!)
        for (i in 0 until 4096) {
            val x = 0.75f * sin(2.0 * PI * 1000.0 * i / sr).toFloat()
            val y = limit(x)
            assertEquals("Limiter must not reduce volume at nominal level", x, y, 1e-6f)
        }
        assertEquals(1.0f, gain, 1e-6f)

        // 2. Heavy overload (+12 dB GAIN = 4x on 0.85 track = 3.4 peak): MUST stay <= 0.995 with zero clip
        var maxOut = 0f
        for (i in 0 until 4096) {
            val x = 3.4f * sin(2.0 * PI * 120.0 * i / sr).toFloat()
            val y = limit(x)
            maxOut = max(maxOut, abs(y))
        }
        assertTrue("Master limiter must prevent digital clipping (maxOut=$maxOut)", maxOut <= 0.995f)
        assertTrue("Master limiter must preserve audible output near ceiling (maxOut=$maxOut)", maxOut >= 0.90f)
        assertTrue("Master limiter gain reduction must engage under overload (gain=$gain)", gain < 0.4f)
    }

    // -------------------------------------------------------------------------
    // Priority 2 — Crossfader (5 Curves) & AutoFade Lifecycle Logging
    // -------------------------------------------------------------------------

    @Test
    fun crossfader_allFiveCurvesAreContinuousAndExactAtExtremes() {
        for (curve in AutoFadeCurve.values()) {
            val (a0, b0) = DjConsoleMath.evaluateFadeCurve(curve, 0f)
            val (a1, b1) = DjConsoleMath.evaluateFadeCurve(curve, 1f)
            assertEquals("${curve.name} at x=0 must give Deck A = 1.0", 1f, a0, 1e-4f)
            assertEquals("${curve.name} at x=0 must give Deck B = 0.0", 0f, b0, 1e-4f)
            assertEquals("${curve.name} at x=1 must give Deck A = 0.0", 0f, a1, 1e-4f)
            assertEquals("${curve.name} at x=1 must give Deck B = 1.0", 1f, b1, 1e-4f)

            var prevA = a0
            var prevB = b0
            for (step in 1..100) {
                val x = step / 100f
                val (gA, gB) = DjConsoleMath.evaluateFadeCurve(curve, x)
                assertTrue("${curve.name} gainA must decrease monotonically at x=$x", gA <= prevA + 1e-5f)
                assertTrue("${curve.name} gainB must increase monotonically at x=$x", gB >= prevB - 1e-5f)
                prevA = gA
                prevB = gB
            }
        }
    }

    @Test
    fun autoFadeTracker_logsStartProgressMilestonesAndCompletion() {
        val tracker = AutoFadeDiagnosticTracker()
        val start = tracker.onStartCommand(
            newDirection = AutoFadeDirection.A_TO_B,
            newCurve = AutoFadeCurve.CONSTANT_POWER,
            newDurationSeconds = 6f,
            currentCrossfader = 0f
        )
        assertTrue(start.shouldStartEngine)
        assertEquals(1, start.logEvents.size)
        assertTrue(start.logEvents[0].contains("AutoFade START"))
        assertTrue(start.logEvents[0].contains("dir=A→B"))
        assertTrue(start.logEvents[0].contains("curve=PWR"))
        assertTrue(tracker.isTrackingActive())

        val p10 = tracker.onTelemetryTick(true, 0.10f, 0.10f, 0.99f, 0.16f)
        assertTrue("Below 25% should not spam logs", p10.isEmpty())

        val p25 = tracker.onTelemetryTick(true, 0.25f, 0.25f, 0.92f, 0.38f)
        assertEquals(1, p25.size)
        assertTrue(p25[0].contains("AutoFade PROGRESS 25%"))
        assertTrue(p25[0].contains("gA=92%"))

        val p50 = tracker.onTelemetryTick(true, 0.50f, 0.50f, 0.71f, 0.71f)
        assertEquals(1, p50.size)
        assertTrue(p50[0].contains("AutoFade PROGRESS 50%"))

        val p75 = tracker.onTelemetryTick(true, 0.75f, 0.75f, 0.38f, 0.92f)
        assertEquals(1, p75.size)
        assertTrue(p75[0].contains("AutoFade PROGRESS 75%"))

        val done = tracker.onTelemetryTick(false, 1.00f, 1.00f, 0.00f, 1.00f)
        assertEquals(1, done.size)
        assertTrue(done[0].contains("AutoFade COMPLETE"))
        assertTrue(done[0].contains("x=1.00"))
        assertFalse(tracker.isTrackingActive())
    }

    @Test
    fun autoFadeTracker_handlesTwoSuccessiveCommandsCleanly() {
        val tracker = AutoFadeDiagnosticTracker()
        val first = tracker.onStartCommand(AutoFadeDirection.A_TO_B, AutoFadeCurve.LINEAR, 8f, 0.0f)
        assertTrue(first.shouldStartEngine)

        // Second command arrives mid-transition (at x = 0.42) reversing B -> A
        val second = tracker.onStartCommand(AutoFadeDirection.B_TO_A, AutoFadeCurve.S_CURVE, 4f, 0.42f)
        assertTrue(second.shouldStartEngine)
        assertEquals(2, second.logEvents.size)
        assertTrue(second.logEvents[0].contains("AutoFade CANCEL motif=SUPERSEDED_BY_NEW_COMMAND"))
        assertTrue(second.logEvents[1].contains("AutoFade START dir=B→A"))
        assertTrue(second.logEvents[1].contains("x=0.42->0.00"))
        assertTrue(tracker.isTrackingActive())
    }

    @Test
    fun autoFadeTracker_handlesManualCrossfaderOverrideAndUserStopAndAlreadyAtTarget() {
        val tracker = AutoFadeDiagnosticTracker()

        // Already at target A -> B when x == 1.0
        val already = tracker.onStartCommand(AutoFadeDirection.A_TO_B, AutoFadeCurve.SMOOTH, 5f, 1.0f)
        assertFalse(already.shouldStartEngine)
        assertTrue(already.logEvents.single().contains("ALREADY_AT_TARGET"))

        // Manual override cancels active fade with explicit reason
        tracker.onStartCommand(AutoFadeDirection.B_TO_A, AutoFadeCurve.SHARP_CUT, 5f, 1.0f)
        val overrideMsg = tracker.onCancel(AutoFadeCancelReason.MANUAL_CROSSFADER_OVERRIDE, 0.62f, 0.08f, 0.92f)
        assertNotNull(overrideMsg)
        assertTrue(overrideMsg!!.contains("motif=MANUAL_CROSSFADER_OVERRIDE"))
        assertFalse(tracker.isTrackingActive())

        // Subsequent manual drags while idle must not emit duplicate cancel spam
        assertNull(tracker.onCancel(AutoFadeCancelReason.MANUAL_CROSSFADER_OVERRIDE, 0.55f, 0.27f, 0.73f))

        // Explicit USER_STOP
        tracker.onStartCommand(AutoFadeDirection.A_TO_B, AutoFadeCurve.CONSTANT_POWER, 8f, 0.2f)
        val stopMsg = tracker.onCancel(AutoFadeCancelReason.USER_STOP, 0.4f, 0.81f, 0.59f)
        assertNotNull(stopMsg)
        assertTrue(stopMsg!!.contains("motif=USER_STOP"))
        assertFalse(tracker.isTrackingActive())
    }

    // -------------------------------------------------------------------------
    // BPM-DSK Studio DJ Extensions: Pitch, Master Tempo OLA, BPM Sync, Auto-Loop, PFL/AGC/W
    // -------------------------------------------------------------------------

    @Test
    fun pitchMath_faderRoundTripCenterDetentAndEffectiveBpm() {
        assertEquals(0.5f, DjConsoleMath.pitchPercentToFader(0f), 1e-5f)
        assertEquals(1.0f, DjConsoleMath.pitchPercentToFader(16f), 1e-5f)
        assertEquals(0.0f, DjConsoleMath.pitchPercentToFader(-16f), 1e-5f)

        // Small jitter around center snaps cleanly to 0.0%
        assertEquals(0f, DjConsoleMath.faderToPitchPercent(0.502f), 1e-5f)
        assertEquals(8f, DjConsoleMath.faderToPitchPercent(0.75f), 1e-4f)
        assertEquals(-8f, DjConsoleMath.faderToPitchPercent(0.25f), 1e-4f)

        // Effective BPM updates only when pitch is enabled
        assertEquals(120.0, DjConsoleMath.computeEffectiveBpm(120.0, pitchEnabled = false, pitchPercent = 10f)!!, 1e-4)
        assertEquals(132.0, DjConsoleMath.computeEffectiveBpm(120.0, pitchEnabled = true, pitchPercent = 10f)!!, 1e-4)
        assertEquals("+5.5%", DjConsoleMath.formatPitchPercent(5.5f, enabled = true))
        assertEquals("0.0%", DjConsoleMath.formatPitchPercent(5.5f, enabled = false))
    }

    @Test
    fun bpmSync_matchesDirectAndOctaveFoldedTemposWithinPitchRange() {
        // Direct match: 120 -> 126 BPM = +5.0%
        assertEquals(5.0f, DjConsoleMath.computeSyncPitchPercent(120.0, 126.0)!!, 1e-3f)

        // Half/double-time octave fold: 140 BPM deck syncing to 73.5 BPM target (2x = 147 BPM => +5.0%)
        assertEquals(5.0f, DjConsoleMath.computeSyncPitchPercent(140.0, 73.5)!!, 1e-3f)

        // Extreme mismatch clamps cleanly to +/-16%
        assertEquals(16.0f, DjConsoleMath.computeSyncPitchPercent(100.0, 130.0)!!, 1e-3f)
        assertNull(DjConsoleMath.computeSyncPitchPercent(null, 128.0))
    }

    @Test
    fun autoLoopAndMasterTempoHannOla_invariantsHold() {
        assertEquals(2.0, DjConsoleMath.computeAutoLoopSeconds(120.0, beats = 4), 1e-4)
        assertEquals(1.875, DjConsoleMath.computeAutoLoopSeconds(128.0, beats = 4), 1e-4)
        assertEquals(2.0, DjConsoleMath.computeAutoLoopSeconds(null, beats = 4), 1e-4)

        // Complementary Hann dual-tap window sum must equal 1.0 everywhere (zero amplitude modulation)
        for (step in 0..100) {
            val p1 = step / 100.0
            val p2 = if (p1 >= 0.5) p1 - 0.5 else p1 + 0.5
            val w1 = 0.5 - 0.5 * cos(2.0 * PI * p1)
            val w2 = 0.5 - 0.5 * cos(2.0 * PI * p2)
            assertEquals("Hann OLA window sum must be constant 1.0 at p=$p1", 1.0, w1 + w2, 1e-12)
        }
    }

    @Test
    fun djStateDefaults_hotCuesLoopPflAgcWaitAreSafeAndClean() {
        val deck = DeckUiState()
        assertFalse(deck.pitchEnabled)
        assertEquals(0f, deck.pitchPercent, 1e-6f)
        assertFalse(deck.masterTempo)
        assertEquals(listOf<Float?>(null, null, null), deck.hotCuesSeconds)
        assertFalse(deck.loopActive)

        val mixer = MixerConsoleState()
        assertFalse(mixer.deckAPfl)
        assertFalse(mixer.deckBPfl)
        assertFalse(mixer.samplePfl)
        assertFalse(mixer.masterAgcEnabled)
        assertFalse(mixer.autoFadeAutoStartDeck)
    }

    @Test
    fun dspDiagnosticFormatter_recordsEqGainNativeReadbackAndStagePeaks() {
        val eqA = DeckEqState(gainDb = 3.5f, lowDb = 6.0f, midDb = -2.0f, highDb = 1.5f, enabled = true)
        val eqB = DeckEqState(gainDb = 0f, lowDb = 0f, midDb = 0f, highDb = 0f, enabled = false)

        val changeLine = DspDiagnosticFormatter.formatEqParamChange(
            deckIndex = 0,
            paramName = "LOW",
            requestedDb = 6.0f,
            eqState = eqA,
            nativeGainDb = 3.5f,
            nativeLowDb = 6.0f,
            nativeMidDb = -2.0f,
            nativeHighDb = 1.5f
        )
        assertTrue(changeLine.contains("EQ Deck A LOW=+6.0dB"))
        assertTrue(changeLine.contains("ui[eq=ON G=+3.5 L=+6.0 M=-2.0 H=+1.5]"))
        assertTrue(changeLine.contains("native[G=+3.5 L=+6.0 M=-2.0 H=+1.5]"))

        val auditLine = DspDiagnosticFormatter.formatStageAuditSnapshot(
            deckAEq = eqA,
            deckBEq = eqB,
            preEqA = 0.88f,
            postEqA = 1.44f,
            postFaderA = 0.72f,
            preEqB = 0.0f,
            postEqB = 0.0f,
            postFaderB = 0.0f,
            samplePeak = 0.12f,
            preLimMaster = 0.74f,
            postLimMaster = 0.74f,
            limiterGrDb = 0.0f,
            nanCount = 0L,
            clipCount = 0L
        )
        assertTrue(auditLine.contains("A[eq=ON G=+3.5 L=+6.0 M=-2.0 H=+1.5 preEQ=0.88 postEQ=1.44 fdr=0.72]"))
        assertTrue(auditLine.contains("B[eq=OFF"))
        assertTrue(auditLine.contains("MSTR[preLim=0.74 postLim=0.74 limGR=0.0dB]"))
        assertTrue(auditLine.contains("err[nan=0 clip=0]"))
    }

    @Test
    fun telemetryState_preservesUnclampedPostEqAndPreLimiterPeaksUpTo8() {
        val telemetry = StudioTelemetryState()
        telemetry.updateLevels(
            levelA = 0.72f,
            levelB = 0.0f,
            master = 0.98f,
            preFaderPeakA = 2.37f,
            preFaderPeakB = 0.0f,
            sampleLevel = 0.15f,
            limiterGrDb = -1.8f,
            preEqPeakA = 0.88f,
            preEqPeakB = 0.0f,
            masterPreLimPeak = 1.21f
        )
        assertEquals(0.88f, telemetry.deckAPreEqPeak, 1e-5f)
        assertEquals(2.37f, telemetry.deckAPreFaderPeak, 1e-5f)
        assertEquals(1.21f, telemetry.masterPreLimiterPeak, 1e-5f)
        assertEquals(0.98f, telemetry.masterLevel, 1e-5f)
        assertEquals(-1.8f, telemetry.masterLimiterGrDb, 1e-5f)
        assertEquals(0f, TelemetryPolicy.clampPeak(Float.NaN), 1e-6f)
        assertEquals(8f, TelemetryPolicy.clampPeak(12.5f), 1e-6f)
    }

    // -------------------------------------------------------------------------
    // Pro SYNC (BPM Sync + Beat Sync + Half/Double-Time + Safety Limits) Suite
    // -------------------------------------------------------------------------

    @Test
    fun proSyncPlan_handlesAllSixMandatoryTempoTransitionsAndSafetyLimits() {
        // 1. Mandatory 90 -> 120 BPM (+33.33% direct, NOT clamped at +16%)
        val p90to120 = DjConsoleMath.computeProSyncPlan(90.0, 120.0)!!
        assertEquals(DjConsoleMath.SyncTempoRelation.DIRECT, p90to120.relation)
        assertEquals(120.0, p90to120.resultingDeckBpm, 1e-3)
        assertEquals(33.3333f, p90to120.pitchPercent, 1e-2f)
        assertFalse(p90to120.clampedBySafetyLimit)

        // 2. Mandatory 120 -> 90 BPM (-25.0% direct)
        val p120to90 = DjConsoleMath.computeProSyncPlan(120.0, 90.0)!!
        assertEquals(DjConsoleMath.SyncTempoRelation.DIRECT, p120to90.relation)
        assertEquals(90.0, p120to90.resultingDeckBpm, 1e-3)
        assertEquals(-25.0f, p120to90.pitchPercent, 1e-2f)

        // 3. Mandatory 100 -> 128 BPM (+28.0% direct)
        val p100to128 = DjConsoleMath.computeProSyncPlan(100.0, 128.0)!!
        assertEquals(DjConsoleMath.SyncTempoRelation.DIRECT, p100to128.relation)
        assertEquals(128.0, p100to128.resultingDeckBpm, 1e-3)
        assertEquals(28.0f, p100to128.pitchPercent, 1e-2f)

        // 4. Mandatory 128 -> 100 BPM (-21.875% direct)
        val p128to100 = DjConsoleMath.computeProSyncPlan(128.0, 100.0)!!
        assertEquals(DjConsoleMath.SyncTempoRelation.DIRECT, p128to100.relation)
        assertEquals(100.0, p128to100.resultingDeckBpm, 1e-3)
        assertEquals(-21.875f, p128to100.pitchPercent, 1e-2f)

        // 5. Mandatory 70 -> 140 BPM (Half-Time 1:2 musical lock AND WIDE direct 2.0x)
        val p70to140Half = DjConsoleMath.computeProSyncPlan(70.0, 140.0, allowHalfDouble = true)!!
        assertEquals(DjConsoleMath.SyncTempoRelation.HALF_TIME, p70to140Half.relation)
        assertEquals(1.0, p70to140Half.targetRatio, 1e-5)
        assertEquals(70.0, p70to140Half.resultingDeckBpm, 1e-3)

        val p70to140Direct = DjConsoleMath.computeProSyncPlan(
            slaveBaseBpm = 70.0,
            masterEffectiveBpm = 140.0,
            safetyLimit = DjConsoleMath.SyncSafetyLimit.WIDE_100,
            allowHalfDouble = false
        )!!
        assertEquals(DjConsoleMath.SyncTempoRelation.DIRECT, p70to140Direct.relation)
        assertEquals(140.0, p70to140Direct.resultingDeckBpm, 1e-3)

        // 6. Mandatory 140 -> 70 BPM (Double-Time 2:1 musical lock AND WIDE direct 0.5x)
        val p140to70Dbl = DjConsoleMath.computeProSyncPlan(140.0, 70.0, allowHalfDouble = true)!!
        assertEquals(DjConsoleMath.SyncTempoRelation.DOUBLE_TIME, p140to70Dbl.relation)
        assertEquals(1.0, p140to70Dbl.targetRatio, 1e-5)
        assertEquals(140.0, p140to70Dbl.resultingDeckBpm, 1e-3)

        val p140to70Direct = DjConsoleMath.computeProSyncPlan(
            slaveBaseBpm = 140.0,
            masterEffectiveBpm = 70.0,
            safetyLimit = DjConsoleMath.SyncSafetyLimit.WIDE_100,
            allowHalfDouble = false
        )!!
        assertEquals(70.0, p140to70Direct.resultingDeckBpm, 1e-3)

        // Configurable safety limit STANDARD (±16%) must clamp 90->120 cleanly and report clamped=true
        val clamped16 = DjConsoleMath.computeProSyncPlan(
            slaveBaseBpm = 90.0,
            masterEffectiveBpm = 120.0,
            safetyLimit = DjConsoleMath.SyncSafetyLimit.STANDARD_16
        )!!
        assertTrue(clamped16.clampedBySafetyLimit)
        assertEquals(16.0f, clamped16.pitchPercent, 1e-2f)
        assertEquals(104.4, clamped16.resultingDeckBpm, 1e-2)
    }

    @Test
    fun beatPhaseAlignment_computesExactOffsetAndZeroErrorAfterCompensation() {
        // Master 120 BPM (firstBeat=0.10s) at 4.225s -> beatPos = 8.25 -> phase = 0.25
        // Slave 90 BPM (firstBeat=0.20s) at 2.60s -> beatPos = 3.60 -> phase = 0.60
        // err = wrapHalf(0.60 - 0.25) = +0.35 beats ahead
        val errBefore = DjConsoleMath.computeSignedPhaseErrorBeats(
            slavePosSec = 2.60,
            slaveBaseBpm = 90.0,
            slaveFirstBeatSec = 0.20,
            masterPosSec = 4.225,
            masterBaseBpm = 120.0,
            masterFirstBeatSec = 0.10,
            multiplier = 1.0
        )
        assertEquals(0.35, errBefore, 1e-4)

        val alignedPos = DjConsoleMath.computeAlignedPositionSeconds(
            slavePosSec = 2.60,
            slaveDurationSec = 180.0,
            slaveBaseBpm = 90.0,
            errSlaveBeats = errBefore
        )
        val errAfter = DjConsoleMath.computeSignedPhaseErrorBeats(
            slavePosSec = alignedPos,
            slaveBaseBpm = 90.0,
            slaveFirstBeatSec = 0.20,
            masterPosSec = 4.225,
            masterBaseBpm = 120.0,
            masterFirstBeatSec = 0.10,
            multiplier = 1.0
        )
        assertEquals(0.0, errAfter, 1e-5)

        // Verify Half-Time 70 -> 140 (multiplier = 0.5) stays phase-locked over time
        val errHalf = DjConsoleMath.computeSignedPhaseErrorBeats(
            slavePosSec = 60.0 / 70.0 * 2.0, // beat 2 of 70 BPM
            slaveBaseBpm = 70.0,
            slaveFirstBeatSec = 0.0,
            masterPosSec = 60.0 / 140.0 * 4.0, // beat 4 of 140 BPM
            masterBaseBpm = 140.0,
            masterFirstBeatSec = 0.0,
            multiplier = 0.5
        )
        assertEquals(0.0, errHalf, 1e-5)

        // Verify extended effectiveBpm supports > ±16% cleanly
        assertEquals(120.0, DjConsoleMath.computeEffectiveBpm(90.0, true, 33.3333f)!!, 1e-2)
        assertEquals("+33.3%", DjConsoleMath.formatPitchPercent(33.3333f, true))
        assertEquals("-25.0%", DjConsoleMath.formatPitchPercent(-25.0f, true))
        assertEquals("+12ms", DjConsoleMath.formatPhaseOffsetMs(12.2f))
        assertEquals("-8ms", DjConsoleMath.formatPhaseOffsetMs(-7.9f))
    }

    @Test
    fun syncTelemetryAndAmbiguousBpmFlag_isolateHighFrequencyPhaseAndProtectBadGrids() {
        val telemetry = StudioTelemetryState()
        telemetry.updateSyncTelemetry(
            phaseA = 0.25f,
            phaseB = 0.75f,
            errBeatsA = Float.NaN,
            errBeatsB = -0.12f,
            errMsA = Float.POSITIVE_INFINITY,
            errMsB = -60.5f
        )
        assertEquals(0.25f, telemetry.deckABeatPhase, 1e-5f)
        assertEquals(0.75f, telemetry.deckBBeatPhase, 1e-5f)
        assertEquals(0f, telemetry.deckAPhaseErrorBeats, 1e-5f)
        assertEquals(-0.12f, telemetry.deckBPhaseErrorBeats, 1e-5f)
        assertEquals(0f, telemetry.deckAPhaseErrorMs, 1e-5f)
        assertEquals(-60.5f, telemetry.deckBPhaseErrorMs, 1e-5f)

        val ambiguousDeck = DeckUiState(
            loaded = true,
            metadata = DeckTrackMetadata(title = "Ambient", bpm = 112.0),
            bpmConfidence = 0.20
        )
        assertTrue(ambiguousDeck.isBpmAmbiguous())

        val confidentDeck = ambiguousDeck.copy(bpmConfidence = 0.85)
        assertFalse(confidentDeck.isBpmAmbiguous())
    }
}
