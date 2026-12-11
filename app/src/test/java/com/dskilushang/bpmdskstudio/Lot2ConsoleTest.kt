package com.dskilushang.bpmdskstudio

import com.dskilushang.bpmdskstudio.ui.theme.ConsoleResponsiveCalculator
import com.dskilushang.bpmdskstudio.ui.theme.VuPeakDecayMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot2ConsoleTest {

    @Test
    fun vuPeakDecayMath_resetsCleanlyToZeroOnSilenceAndDecaysSmoothlyWhileActive() {
        // Rising transient updates peak immediately
        assertEquals(0.85f, VuPeakDecayMath.nextPeak(currentPeak = 0.2f, incomingLevel = 0.85f), 1e-5f)

        // Active signal below peak decays smoothly by DECAY_STEP
        val decayed = VuPeakDecayMath.nextPeak(currentPeak = 0.85f, incomingLevel = 0.30f)
        assertEquals(0.85f - VuPeakDecayMath.DECAY_STEP, decayed, 1e-5f)

        // Sudden drop to silence clears peak cleanly (prevents frozen peak bar after STOP)
        assertEquals(0f, VuPeakDecayMath.nextPeak(currentPeak = 0.85f, incomingLevel = 0f), 1e-5f)
        assertEquals(0f, VuPeakDecayMath.nextPeak(currentPeak = 0.85f, incomingLevel = 0.005f), 1e-5f)

        // Non-finite inputs are handled safely
        assertEquals(0f, VuPeakDecayMath.nextPeak(currentPeak = Float.NaN, incomingLevel = Float.NaN), 1e-5f)
    }

    @Test
    fun responsiveVerticalBudget_collapsedWorkspaceExpandsUpperConsoleSignificantly() {
        val phone = ConsoleResponsiveCalculator.calculate(640f, 360f)
        val openHeight = phone.upperConsoleHeightDp(workspaceOpen = true)
        val collapsedHeight = phone.upperConsoleHeightDp(workspaceOpen = false)

        assertTrue("Open upper console on 640x360 must fit Deck controls (>= 165dp), was $openHeight", openHeight >= 165f)
        assertTrue("Collapsed workspace must expand upper console by > 90dp", collapsedHeight - openHeight > 90f)
        assertTrue("Collapsed height must stay within viewport", collapsedHeight < phone.viewportHeightDp)

        val tablet = ConsoleResponsiveCalculator.calculate(1280f, 800f)
        assertTrue(tablet.upperConsoleHeightDp(workspaceOpen = false) > tablet.upperConsoleHeightDp(workspaceOpen = true))
    }

    @Test
    fun intermediateLargePhone_keepsMixerEqTabbedToProtectVerticalFaderTravel() {
        val largePhone = ConsoleResponsiveCalculator.calculate(800f, 430f)
        assertFalse("800x430 should keep EQ tabbed so vertical faders keep full travel", largePhone.showInlineMixerEq)

        val foldable = ConsoleResponsiveCalculator.calculate(840f, 520f)
        assertTrue("Tall foldable 840x520 has enough height for inline EQ", foldable.showInlineMixerEq)

        val tablet = ConsoleResponsiveCalculator.calculate(1024f, 600f)
        assertTrue("Tablet 1024x600 shows inline EQ", tablet.showInlineMixerEq)
    }

    @Test
    fun deckTrackMetadata_handlesMissingFieldsWithoutPlaceholderNoise() {
        val bareTrack = LibraryTrack(
            uri = "content://media/audio/7",
            title = "Raw Groove",
            fileName = "raw_groove.wav",
            format = "wav",
            available = true,
            metadataLoaded = true
        )
        val meta = DeckTrackMetadata.fromLibraryTrack(bareTrack, fallbackDuration = 195f)
        assertEquals("Raw Groove", meta.title)
        assertEquals("", meta.displayArtist())
        assertEquals("--", meta.displayBpm())
        assertEquals("WAV", meta.displayFormat())
        assertEquals(195.0, meta.durationSeconds!!, 1e-4)
        assertEquals("-01:35", DeckTrackMetadata.formatRemainingTime(positionSeconds = 100f, durationSeconds = 195f))
    }
}
