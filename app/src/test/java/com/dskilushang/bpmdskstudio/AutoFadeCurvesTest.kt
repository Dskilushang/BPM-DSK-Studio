package com.dskilushang.bpmdskstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

class AutoFadeCurvesTest {

    @Test
    fun allFiveCurves_haveExactNormalizedEndpointsAndBounds() {
        for (curve in AutoFadeCurve.values()) {
            val (a0, b0) = DjConsoleMath.evaluateFadeCurve(curve, 0f)
            assertEquals("${curve.name} gainA(0)", 1f, a0, 1e-4f)
            assertEquals("${curve.name} gainB(0)", 0f, b0, 1e-4f)

            val (a1, b1) = DjConsoleMath.evaluateFadeCurve(curve, 1f)
            assertEquals("${curve.name} gainA(1)", 0f, a1, 1e-4f)
            assertEquals("${curve.name} gainB(1)", 1f, b1, 1e-4f)

            // Clamping outside [0, 1]
            val (aNeg, bNeg) = DjConsoleMath.evaluateFadeCurve(curve, -2f)
            assertEquals(1f, aNeg, 1e-4f)
            assertEquals(0f, bNeg, 1e-4f)

            val (aOver, bOver) = DjConsoleMath.evaluateFadeCurve(curve, 3f)
            assertEquals(0f, aOver, 1e-4f)
            assertEquals(1f, bOver, 1e-4f)
        }
    }

    @Test
    fun allFiveCurves_areMonotonicSymmetricContinuousAndSaturationSafe() {
        val steps = 1000
        val maxCombinedAmplitude = sqrt(2.0).toFloat() + 1e-3f

        for (curve in AutoFadeCurve.values()) {
            var prevA = 1.01f
            var prevB = -0.01f
            for (i in 0..steps) {
                val x = i / steps.toFloat()
                val (gA, gB) = DjConsoleMath.evaluateFadeCurve(curve, x)

                assertTrue("${curve.name} gainA in [0,1] at $x", gA in 0f..1f)
                assertTrue("${curve.name} gainB in [0,1] at $x", gB in 0f..1f)
                assertTrue("${curve.name} gainA monotonic at $x", gA <= prevA + 1e-5f)
                assertTrue("${curve.name} gainB monotonic at $x", gB >= prevB - 1e-5f)
                assertTrue("${curve.name} saturation safe at $x", (gA + gB) <= maxCombinedAmplitude)

                // Symmetry: gainB(x) == gainA(1 - x)
                val (mirrorA, mirrorB) = DjConsoleMath.evaluateFadeCurve(curve, 1f - x)
                assertEquals("${curve.name} symmetry A at $x", gB, mirrorA, 1e-4f)
                assertEquals("${curve.name} symmetry B at $x", gA, mirrorB, 1e-4f)

                if (i > 0) {
                    // Continuity check: no sudden step jump between consecutive positions
                    val deltaA = abs(gA - prevA)
                    val deltaB = abs(gB - prevB)
                    assertTrue("${curve.name} no jump A at $x (delta=$deltaA)", deltaA < 0.02f)
                    assertTrue("${curve.name} no jump B at $x (delta=$deltaB)", deltaB < 0.02f)
                }

                prevA = gA
                prevB = gB
            }
        }
    }

    @Test
    fun constantPowerCurve_preservesUnitPowerEverywhere() {
        for (i in 0..100) {
            val x = i / 100f
            val (gA, gB) = DjConsoleMath.evaluateFadeCurve(AutoFadeCurve.CONSTANT_POWER, x)
            assertEquals("Power at $x", 1f, gA * gA + gB * gB, 1e-4f)
        }
    }

    @Test
    fun allFiveCurves_haveDistinctProfiles() {
        val quarterB = AutoFadeCurve.values().associateWith { DjConsoleMath.evaluateFadeCurve(it, 0.25f).second }
        // Sharp/Cut stays very close to 0 at 0.25; S-Curve < Smooth < Linear < Constant Power
        assertTrue(quarterB[AutoFadeCurve.SHARP_CUT]!! < 0.02f)
        assertTrue(quarterB[AutoFadeCurve.SHARP_CUT]!! < quarterB[AutoFadeCurve.S_CURVE]!!)
        assertTrue(quarterB[AutoFadeCurve.S_CURVE]!! < quarterB[AutoFadeCurve.SMOOTH]!!)
        assertTrue(quarterB[AutoFadeCurve.SMOOTH]!! < quarterB[AutoFadeCurve.LINEAR]!!)
        assertTrue(quarterB[AutoFadeCurve.LINEAR]!! < quarterB[AutoFadeCurve.CONSTANT_POWER]!!)
    }

    @Test
    fun autoFadeDuration_clampsBetween1And30SecondsWithDefault8() {
        assertEquals(8f, DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS, 1e-4f)
        assertEquals(1f, DjConsoleMath.clampAutoFadeDuration(0.1f), 1e-4f)
        assertEquals(30f, DjConsoleMath.clampAutoFadeDuration(90f), 1e-4f)
        assertEquals(12f, DjConsoleMath.clampAutoFadeDuration(12f), 1e-4f)
        assertEquals(8f, DjConsoleMath.clampAutoFadeDuration(Float.NaN), 1e-4f)
    }

    @Test
    fun smoothedTransition_cancelAndManualHandoffInBothDirections_hasZeroAudioClicks() {
        val sampleRate = 48000.0
        val alpha = (1.0 - exp(-1.0 / (0.008 * sampleRate))).toFloat()

        for (curve in AutoFadeCurve.values()) {
            for (direction in AutoFadeDirection.values()) {
                val startX = if (direction == AutoFadeDirection.A_TO_B) 0f else 1f
                val targetX = if (direction == AutoFadeDirection.A_TO_B) 1f else 0f
                var (smoothA, smoothB) = DjConsoleMath.evaluateFadeCurve(curve, startX)
                var currentX = startX
                val totalSamples = (2.0 * sampleRate).toInt()
                val cancelAt = totalSamples / 2

                for (s in 1..totalSamples) {
                    val prevA = smoothA
                    val prevB = smoothB
                    currentX = if (s < cancelAt) {
                        val p = s / totalSamples.toFloat()
                        startX + (targetX - startX) * p
                    } else if (s == cancelAt) {
                        // Cancel and immediately jump manual crossfader slightly in reverse
                        (currentX + if (direction == AutoFadeDirection.A_TO_B) -0.15f else 0.15f).coerceIn(0f, 1f)
                    } else {
                        currentX
                    }

                    val (tA, tB) = DjConsoleMath.evaluateFadeCurve(curve, currentX)
                    smoothA += alpha * (tA - smoothA)
                    smoothB += alpha * (tB - smoothB)

                    assertTrue(
                        "${curve.name} ${direction.name} click-free A at sample $s",
                        abs(smoothA - prevA) < 0.005f
                    )
                    assertTrue(
                        "${curve.name} ${direction.name} click-free B at sample $s",
                        abs(smoothB - prevB) < 0.005f
                    )
                }
            }
        }
    }
}
