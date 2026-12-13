package com.dskilushang.bpmdskstudio

import com.dskilushang.bpmdskstudio.ui.theme.ConsoleResponsiveCalculator
import com.dskilushang.bpmdskstudio.ui.theme.ScreenTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BpmDeckReconstructionTest {

    private fun samplePlaylist(): List<LibraryTrack> = listOf(
        LibraryTrack(uri = "content://track/1", title = "Intro Groove", artist = "DJ A", available = true, metadataLoaded = true),
        LibraryTrack(uri = "content://track/2", title = "Peak Hour", artist = "DJ B", available = false, metadataLoaded = true),
        LibraryTrack(uri = "content://track/3", title = "Sunset Mix", artist = "DJ C", available = true, metadataLoaded = true),
        LibraryTrack(uri = "content://track/4", title = "Outro Dub", artist = "DJ D", available = true, metadataLoaded = true)
    )

    @Test
    fun samplePlayerGridOrder_matchesAuthenticBpmStudio789_456_123() {
        val matrix = BpmSamplePlayerLayout.displayNumbersMatrix()
        assertEquals(listOf(7, 8, 9), matrix[0])
        assertEquals(listOf(4, 5, 6), matrix[1])
        assertEquals(listOf(1, 2, 3), matrix[2])

        // All 9 JUCE pad indices 0..8 represented once
        val flatIndices = BpmSamplePlayerLayout.PAD_GRID_INDICES.flatten().sorted()
        assertEquals((0..8).toList(), flatIndices)

        // Previous pad wraps cleanly 0 -> 8 -> 7
        assertEquals(8, BpmSamplePlayerLayout.previousPadIndex(0))
        assertEquals(7, BpmSamplePlayerLayout.previousPadIndex(8))
    }

    @Test
    fun workspaceModules_doesNotDuplicateSamplePlayerInLowerWorkspace() {
        val moduleNames = WorkspaceModule.values().map { it.name }
        assertFalse("Lower workspace must not expose a competing SAMPLES pad module", moduleNames.contains("SAMPLES"))
        assertTrue(moduleNames.contains("PLAYLIST"))
        assertTrue(moduleNames.contains("LIBRARY"))
        assertTrue(moduleNames.contains("EQ_FX"))
    }

    @Test
    fun naturalTrackEndGuard_rejectsManualPauseStopCueSeekAndDoubleTriggers() {
        // Genuine natural end-of-track: playing -> stopped near duration, not user-stopped, not yet consumed
        assertTrue(
            DeckAutoAdvancePolicy.isNaturalTrackEnd(
                wasPlaying = true,
                nowPlaying = false,
                userStoppedOrPaused = false,
                alreadyConsumedForGeneration = false,
                loaded = true,
                loading = false,
                positionSeconds = 179.80f,
                durationSeconds = 180.0f
            )
        )

        // User pressed PAUSE/STOP/CUE -> MUST NOT trigger
        assertFalse(
            DeckAutoAdvancePolicy.isNaturalTrackEnd(
                wasPlaying = true,
                nowPlaying = false,
                userStoppedOrPaused = true,
                alreadyConsumedForGeneration = false,
                loaded = true,
                loading = false,
                positionSeconds = 179.90f,
                durationSeconds = 180.0f
            )
        )

        // Already consumed for this loadGenerationId -> prevents multiple triggers across 65ms ticks
        assertFalse(
            DeckAutoAdvancePolicy.isNaturalTrackEnd(
                wasPlaying = true,
                nowPlaying = false,
                userStoppedOrPaused = false,
                alreadyConsumedForGeneration = true,
                loaded = true,
                loading = false,
                positionSeconds = 179.95f,
                durationSeconds = 180.0f
            )
        )

        // Stopped mid-track (not within end margin) -> MUST NOT trigger
        assertFalse(
            DeckAutoAdvancePolicy.isNaturalTrackEnd(
                wasPlaying = true,
                nowPlaying = false,
                userStoppedOrPaused = false,
                alreadyConsumedForGeneration = false,
                loaded = true,
                loading = false,
                positionSeconds = 95.0f,
                durationSeconds = 180.0f
            )
        )
    }

    @Test
    fun autoNextRepeatShuffle_resolveSafelySkippingUnavailableTracks() {
        val playlist = samplePlaylist() // track/2 is unavailable

        // Default all OFF -> NONE
        assertEquals(
            TrackEndActionType.NONE,
            DeckAutoAdvancePolicy.resolveTrackEndAction(DeckPlaybackModes(), "content://track/1", playlist).action
        )

        // Repeat alone -> repeats current track
        assertEquals(
            TrackEndActionType.REPEAT_CURRENT,
            DeckAutoAdvancePolicy.resolveTrackEndAction(
                DeckPlaybackModes(repeat = true),
                "content://track/1",
                playlist
            ).action
        )

        // Auto-Next -> skips unavailable track/2 and advances to track/3
        val next = DeckAutoAdvancePolicy.resolveTrackEndAction(
            DeckPlaybackModes(autoNext = true),
            "content://track/1",
            playlist
        )
        assertEquals(TrackEndActionType.LOAD_AND_PLAY_TRACK, next.action)
        assertEquals("content://track/3", next.targetTrack?.uri)

        // Auto-Next at end of playlist without Repeat -> stops cleanly
        assertEquals(
            TrackEndActionType.NONE,
            DeckAutoAdvancePolicy.resolveTrackEndAction(
                DeckPlaybackModes(autoNext = true, repeat = false),
                "content://track/4",
                playlist
            ).action
        )

        // Auto-Next + Repeat at end of playlist -> wraps cleanly to first available track
        val wrapped = DeckAutoAdvancePolicy.resolveTrackEndAction(
            DeckPlaybackModes(autoNext = true, repeat = true),
            "content://track/4",
            playlist
        )
        assertEquals("content://track/1", wrapped.targetTrack?.uri)

        // Auto-Next + Shuffle -> avoids current track when >= 2 available
        val shuffled = DeckAutoAdvancePolicy.resolveTrackEndAction(
            modes = DeckPlaybackModes(autoNext = true, shuffle = true),
            currentTrackUri = "content://track/1",
            playlistTracks = playlist,
            randomIndexProvider = { 0 }
        )
        assertEquals(TrackEndActionType.LOAD_AND_PLAY_TRACK, shuffled.action)
        assertNotEquals("content://track/1", shuffled.targetTrack?.uri)
        assertTrue(shuffled.targetTrack?.available == true)
    }

    @Test
    fun trackStepAndSearchHelpers_followBpmStudioTransportRules() {
        val playlist = samplePlaylist()

        // TRACK Prev >= 2.0s restarts current track; < 2.0s steps backwards
        assertTrue(DeckAutoAdvancePolicy.shouldRestartCurrentOnPrev(loaded = true, currentPositionSeconds = 2.5f))
        assertFalse(DeckAutoAdvancePolicy.shouldRestartCurrentOnPrev(loaded = true, currentPositionSeconds = 1.2f))

        assertEquals("content://track/3", DeckAutoAdvancePolicy.resolveTrackStep(+1, "content://track/1", playlist)?.uri)
        assertEquals("content://track/1", DeckAutoAdvancePolicy.resolveTrackStep(-1, "content://track/3", playlist)?.uri)
        assertNull(DeckAutoAdvancePolicy.resolveTrackStep(+1, null, emptyList()))

        // SEARCH back / fwd clamp cleanly to 0..duration
        assertEquals(0f, DeckAutoAdvancePolicy.computeSearchPosition(3f, 200f, -5f), 1e-4f)
        assertEquals(200f, DeckAutoAdvancePolicy.computeSearchPosition(198f, 200f, +5f), 1e-4f)
        assertEquals(65f, DeckAutoAdvancePolicy.computeSearchPosition(60f, 200f, +5f), 1e-4f)

        // LCD TRACK index formatting
        assertEquals("01", DeckAutoAdvancePolicy.formatTrackIndex(1))
        assertEquals("12", DeckAutoAdvancePolicy.formatTrackIndex(12))
        assertEquals("--", DeckAutoAdvancePolicy.formatTrackIndex(null))
    }

    @Test
    fun z2453AndTabletResponsiveProfiles_activateSimultaneousStackCorrectlyWithoutOverflow() {
        // Z2453 Android 14 raw landscape (800x360 dp)
        val z2453 = ConsoleResponsiveCalculator.calculate(
            ConsoleResponsiveCalculator.REFERENCE_Z2453_WIDTH_DP,
            ConsoleResponsiveCalculator.REFERENCE_Z2453_HEIGHT_DP
        )
        assertEquals(ScreenTier.COMPACT_PHONE, z2453.tier)
        assertTrue("Z2453 Decks must have generous width (>= 250dp), was ${z2453.estimatedDeckWidthDp}", z2453.estimatedDeckWidthDp >= 250f)
        assertTrue("Z2453 must not overflow horizontally", z2453.totalUpperHorizontalDp() <= 801.5f)
        assertFalse("Z2453 with workspace OPEN uses compact PADS/FADE/MIX/EQ selector", z2453.showSimultaneousSampleAndCrossfade(workspaceOpen = true))
        assertTrue("Z2453 with workspace COLLAPSED shows SAMPLE PLAYER + CROSSFADE simultaneously", z2453.showSimultaneousSampleAndCrossfade(workspaceOpen = false))

        // Z2453 safe area after system bars/cutout (760x336 dp)
        val z2453Safe = ConsoleResponsiveCalculator.calculate(
            ConsoleResponsiveCalculator.REFERENCE_Z2453_SAFE_WIDTH_DP,
            ConsoleResponsiveCalculator.REFERENCE_Z2453_SAFE_HEIGHT_DP
        )
        assertTrue("Z2453 safe Decks >= 240dp, was ${z2453Safe.estimatedDeckWidthDp}", z2453Safe.estimatedDeckWidthDp >= 240f)
        assertTrue("Z2453 safe must not overflow horizontally", z2453Safe.totalUpperHorizontalDp() <= 761.5f)
        assertTrue("Z2453 safe collapsed shows simultaneous stack", z2453Safe.showSimultaneousSampleAndCrossfade(workspaceOpen = false))

        // Tablet 1024x600 & 1280x800 always show SAMPLE PLAYER + CROSSFADE simultaneously
        val tablet1024 = ConsoleResponsiveCalculator.calculate(1024f, 600f)
        assertTrue(tablet1024.showSimultaneousSampleAndCrossfade(workspaceOpen = true))
        assertTrue(tablet1024.showSimultaneousSampleAndCrossfade(workspaceOpen = false))

        val tablet1280 = ConsoleResponsiveCalculator.calculate(1280f, 800f)
        assertTrue(tablet1280.showSimultaneousSampleAndCrossfade(workspaceOpen = true))
    }
}
