package com.dskilushang.bpmdskstudio

import com.dskilushang.bpmdskstudio.ui.theme.ConsoleResponsiveCalculator
import com.dskilushang.bpmdskstudio.ui.theme.ScreenTier
import com.dskilushang.bpmdskstudio.ui.theme.SliderTouchMath
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot1FoundationTest {

    @Test
    fun responsiveMetrics_reference640x360_fitsWithoutOverflowAndMeetsErgonomicFloors() {
        val m = ConsoleResponsiveCalculator.calculate(640f, 360f)

        assertEquals(ScreenTier.COMPACT_PHONE, m.tier)
        assertTrue(m.isCompact)
        assertEquals(640f, m.totalUpperHorizontalDp(), 1.5f)
        assertTrue("Deck width must remain usable (>= 180dp), was ${m.estimatedDeckWidthDp}", m.estimatedDeckWidthDp >= 180f)
        assertTrue("Mixer width must fit compactly (206..240dp), was ${m.mixerWidthDp}", m.mixerWidthDp in 206f..240f)
        assertEquals(1.0f, m.upperConsoleWeightOpen + m.lowerWorkspaceWeightOpen, 1e-4f)

        // Typography minimum floor (>= 9.5sp everywhere)
        assertTrue(m.microFontSp >= ConsoleResponsiveCalculator.MIN_READABLE_FONT_SP)
        assertTrue(m.labelFontSp >= 10f)
        assertTrue(m.bodyFontSp >= 11f)

        // Touch target floors on 640x360 reference
        assertTrue(m.primaryTransportHeightDp >= 34f)
        assertTrue(m.secondaryActionHeightDp >= 28f)
        assertTrue(m.sliderHeightDp >= 24f)
        assertFalse("Inline EQ should stay tabbed on 640x360", m.showInlineMixerEq)
    }

    @Test
    fun responsiveMetrics_allAndroidProfilesAndIntermediateSizes_scaleCleanlyWithoutOverflow() {
        val viewports = listOf(
            Triple(480f, 320f, ScreenTier.COMPACT_PHONE),
            Triple(640f, 360f, ScreenTier.COMPACT_PHONE),
            Triple(740f, 360f, ScreenTier.COMPACT_PHONE), // Wide but short landscape phone -> safe compact fallback
            Triple(800f, 430f, ScreenTier.LARGE_PHONE),
            Triple(840f, 500f, ScreenTier.LARGE_PHONE),   // Intermediate / foldable
            Triple(915f, 412f, ScreenTier.COMPACT_PHONE), // Tall-screen phone in landscape (h < 420dp)
            Triple(1024f, 600f, ScreenTier.TABLET),
            Triple(1280f, 800f, ScreenTier.TABLET)
        )

        for ((w, h, expectedTier) in viewports) {
            val m = ConsoleResponsiveCalculator.calculate(w, h)
            assertEquals("Tier mismatch for ${w}x${h}", expectedTier, m.tier)
            assertTrue("Horizontal overflow on ${w}x${h}: ${m.totalUpperHorizontalDp()} > $w", m.totalUpperHorizontalDp() <= w + 1.5f)
            assertTrue("Weights must sum to 1 on ${w}x${h}", kotlin.math.abs((m.upperConsoleWeightOpen + m.lowerWorkspaceWeightOpen) - 1f) < 1e-4f)
            assertTrue("Top bar must stay compact vs height on ${w}x${h}", m.topBarHeightDp < h * 0.15f)
            assertTrue("Readable micro font on ${w}x${h}", m.microFontSp >= ConsoleResponsiveCalculator.MIN_READABLE_FONT_SP)
        }

        val phone = ConsoleResponsiveCalculator.calculate(640f, 360f)
        val tablet = ConsoleResponsiveCalculator.calculate(1280f, 800f)
        assertTrue(tablet.mixerWidthDp > phone.mixerWidthDp)
        assertTrue(tablet.primaryTransportHeightDp > phone.primaryTransportHeightDp)
        assertTrue(tablet.showInlineMixerEq)
        assertTrue(tablet.showEngineVersionInTopBar)
    }

    @Test
    fun tempoDecksColors_preservesAllEightProtectedHexTokensExactly() {
        assertEquals(0xFF0D1117L, TempoDecksColors.HEX_CONSOLE_BG)
        assertEquals(0xFF161C24L, TempoDecksColors.HEX_PANEL_SURFACE)
        assertEquals(0xFF1E2631L, TempoDecksColors.HEX_PANEL_ELEVATED)
        assertEquals(0xFF2D3846L, TempoDecksColors.HEX_PANEL_BORDER)
        assertEquals(0xFFFFC247L, TempoDecksColors.HEX_DECK_A)
        assertEquals(0xFF42D6C5L, TempoDecksColors.HEX_DECK_B)
        assertEquals(0xFF2ECC71L, TempoDecksColors.HEX_SUCCESS)
        assertEquals(0xFFFF6B6BL, TempoDecksColors.HEX_DANGER)
    }

    @Test
    fun sliderTouchMath_mapsPaddingAwareCoordinatesAccurately() {
        // Horizontal 200px wide, 10px pad each side -> usable [10, 190]
        assertEquals(0f, SliderTouchMath.horizontalPositionToValue(10f, 200f, 10f, 0f, 1f), 1e-5f)
        assertEquals(0.5f, SliderTouchMath.horizontalPositionToValue(100f, 200f, 10f, 0f, 1f), 1e-5f)
        assertEquals(1f, SliderTouchMath.horizontalPositionToValue(190f, 200f, 10f, 0f, 1f), 1e-5f)
        // Clamped beyond ends
        assertEquals(-18f, SliderTouchMath.horizontalPositionToValue(0f, 200f, 10f, -18f, 12f), 1e-5f)
        assertEquals(12f, SliderTouchMath.horizontalPositionToValue(250f, 200f, 10f, -18f, 12f), 1e-5f)

        // Vertical 120px tall, 10px pad top/bottom -> top=10px is 1.0, bottom=110px is 0.0
        assertEquals(1f, SliderTouchMath.verticalPositionToValue(10f, 120f, 10f), 1e-5f)
        assertEquals(0.5f, SliderTouchMath.verticalPositionToValue(60f, 120f, 10f), 1e-5f)
        assertEquals(0f, SliderTouchMath.verticalPositionToValue(110f, 120f, 10f), 1e-5f)
        assertEquals(0f, SliderTouchMath.verticalPositionToValue(Float.NaN, 120f, 10f), 1e-5f)

        // Crossfader adaptive cap zones
        assertEquals(-1, SliderTouchMath.crossfaderZone(0.15f))
        assertEquals(0, SliderTouchMath.crossfaderZone(0.50f))
        assertEquals(0, SliderTouchMath.crossfaderZone(0.52f))
        assertEquals(1, SliderTouchMath.crossfaderZone(0.85f))
    }

    @Test
    fun deckTrackMetadata_preservesExtractedLibraryFieldsAndFormatsRemainingTime() {
        val libraryTrack = LibraryTrack(
            uri = "content://media/tracks/42",
            title = "Midnight Groove",
            artist = "DJ Kalu",
            album = "Luanda Sessions",
            durationSeconds = 240.0,
            bpm = 128.0,
            format = "flac",
            fileName = "midnight_groove.flac",
            available = true,
            metadataLoaded = true
        )

        val meta = DeckTrackMetadata.fromLibraryTrack(libraryTrack)
        assertEquals("content://media/tracks/42", meta.uri)
        assertEquals("Midnight Groove", meta.title)
        assertEquals("DJ Kalu", meta.displayArtist())
        assertEquals("Luanda Sessions", meta.album)
        assertEquals("128 BPM", meta.displayBpm())
        assertEquals("FLAC", meta.displayFormat())
        assertEquals(240.0, meta.durationSeconds!!, 1e-4)

        assertEquals("-02:18", DeckTrackMetadata.formatRemainingTime(positionSeconds = 102f, durationSeconds = 240f))
        assertEquals("-00:00", DeckTrackMetadata.formatRemainingTime(positionSeconds = 300f, durationSeconds = 240f))
    }

    @Test
    fun telemetryPolicy_isolatesHighFrequencyPollingFromStructuralStateUpdates() {
        val deck = DeckUiState(
            metadata = DeckTrackMetadata(title = "Track A", artist = "Artist A", bpm = 126.0, format = "MP3"),
            loaded = true,
            playing = true,
            durationSeconds = 180f,
            cueSeconds = 15f
        )

        // Steady playback tick (only position changes in StudioTelemetryState) -> NO structural deck update
        assertFalse(TelemetryPolicy.shouldUpdateDeckStructural(deck, playing = true, durationSeconds = 180f, cueSeconds = 15f))
        // Discrete state change (track ends or cue moves) -> structural deck update required
        assertTrue(TelemetryPolicy.shouldUpdateDeckStructural(deck, playing = false, durationSeconds = 180f, cueSeconds = 15f))
        assertTrue(TelemetryPolicy.shouldUpdateDeckStructural(deck, playing = true, durationSeconds = 180f, cueSeconds = 30f))
        assertEquals("Track A", deck.fileName)

        // Mixer structural filter during active Auto Fade
        val mixerFading = MixerConsoleState(crossfader = 0f, autoFadeActive = true)
        assertFalse(TelemetryPolicy.shouldUpdateMixerStructural(mixerFading, fading = true, wasFading = true, liveCrossfader = 0.42f))
        // Once Auto Fade completes, structural state syncs final crossfader position
        assertTrue(TelemetryPolicy.shouldUpdateMixerStructural(mixerFading, fading = false, wasFading = true, liveCrossfader = 1.0f))

        // Unit clamping safety against NaN/Inf
        assertEquals(0f, TelemetryPolicy.clampUnit(Float.NaN), 1e-6f)
        assertEquals(0f, TelemetryPolicy.clampUnit(-0.5f), 1e-6f)
        assertEquals(1f, TelemetryPolicy.clampUnit(2.5f), 1e-6f)
    }
}
