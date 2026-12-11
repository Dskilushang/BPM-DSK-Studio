package com.dskilushang.bpmdskstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot3WorkspaceTest {

    @Test
    fun workspaceMetadataFormatter_includesExtractedMetadataWithoutEmptyNoise() {
        val rich = LibraryTrack(
            uri = "content://media/1",
            title = "Kizomba Night",
            artist = "DJ DSK",
            album = "Luanda Live",
            durationSeconds = 225.0,
            bpm = 104.0,
            format = "flac",
            fileName = "kizomba.flac",
            available = true,
            metadataLoaded = true
        )

        val compactLine = WorkspaceMetadataFormatter.formatTrackSubtitle(rich, compact = true)
        assertEquals("DJ DSK · 03:45 · 104 BPM · FLAC", compactLine)

        val tabletLine = WorkspaceMetadataFormatter.formatTrackSubtitle(rich, compact = false)
        assertEquals("DJ DSK · Luanda Live · 03:45 · 104 BPM · FLAC", tabletLine)
    }

    @Test
    fun workspaceMetadataFormatter_omitsMissingBpmAndGenericAudioPlaceholder() {
        val sparse = LibraryTrack(
            uri = "content://media/2",
            title = "Voice Note",
            artist = null,
            album = null,
            durationSeconds = 65.0,
            bpm = null,
            format = "audio",
            fileName = "voice.audio",
            available = true,
            metadataLoaded = true
        )

        val line = WorkspaceMetadataFormatter.formatTrackSubtitle(sparse, compact = false)
        assertTrue(line.contains("01:05"))
        assertFalse("Should not clutter row with '--' when BPM is missing", line.contains("--"))
        assertFalse("Should not append generic AUDIO tag", line.endsWith("AUDIO"))
    }
}
