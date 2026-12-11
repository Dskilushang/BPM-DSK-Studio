package com.dskilushang.bpmdskstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class LibraryAndPlaylistTest {

    private val sampleTracks = listOf(
        LibraryTrack(
            uri = "content://audio/1",
            title = "Zebra Groove",
            artist = "DJ Alpha",
            album = "Club Nights",
            durationSeconds = 240.0,
            bpm = 128.0,
            format = "MP3",
            fileName = "zebra_groove.mp3",
            available = true
        ),
        LibraryTrack(
            uri = "content://audio/2",
            title = "Ambient Dawn",
            artist = "Solaris",
            album = "Afterhours",
            durationSeconds = 180.0,
            bpm = 96.0,
            format = "WAV",
            fileName = "ambient_dawn.wav",
            available = true
        ),
        LibraryTrack(
            uri = "content://audio/3",
            title = "Mystery Dub",
            artist = null,
            album = null,
            durationSeconds = null,
            bpm = null,
            format = null,
            fileName = "mystery_dub.flac",
            available = false
        )
    )

    @Test
    fun missingMetadata_isClearlyMarkedUnknownAndNeverInvented() {
        val unknown = sampleTracks[2]
        assertEquals("Artiste inconnu", unknown.displayArtist())
        assertEquals("Album inconnu", unknown.displayAlbum())
        assertEquals("Inconnu", unknown.displayFormat())
        assertEquals("--:--", DjConsoleMath.formatOptionalDuration(unknown.durationSeconds))
        assertEquals("--", DjConsoleMath.formatOptionalBpm(unknown.bpm))
    }

    @Test
    fun filterTracks_searchesByTitleArtistAlbumAndFileName() {
        assertEquals(listOf("content://audio/1"), LibraryQueryEngine.filterTracks(sampleTracks, "zebra").map { it.uri })
        assertEquals(listOf("content://audio/2"), LibraryQueryEngine.filterTracks(sampleTracks, "SOLARIS").map { it.uri })
        assertEquals(listOf("content://audio/1"), LibraryQueryEngine.filterTracks(sampleTracks, "club nights").map { it.uri })
        assertEquals(listOf("content://audio/3"), LibraryQueryEngine.filterTracks(sampleTracks, "mystery_dub.flac").map { it.uri })
        assertEquals(3, LibraryQueryEngine.filterTracks(sampleTracks, "   ").size)
    }

    @Test
    fun sortTracks_supportsAllFiveSortModesAndKeepsUnknownsLast() {
        val byTitle = LibraryQueryEngine.sortTracks(sampleTracks, LibrarySortField.TITLE, ascending = true)
        assertEquals(listOf("Ambient Dawn", "Mystery Dub", "Zebra Groove"), byTitle.map { it.title })

        val byArtist = LibraryQueryEngine.sortTracks(sampleTracks, LibrarySortField.ARTIST, ascending = true)
        assertEquals(listOf("Zebra Groove", "Ambient Dawn", "Mystery Dub"), byArtist.map { it.title })

        val byAlbum = LibraryQueryEngine.sortTracks(sampleTracks, LibrarySortField.ALBUM, ascending = true)
        assertEquals(listOf("Ambient Dawn", "Zebra Groove", "Mystery Dub"), byAlbum.map { it.title })

        val byDuration = LibraryQueryEngine.sortTracks(sampleTracks, LibrarySortField.DURATION, ascending = true)
        assertEquals(listOf("Ambient Dawn", "Zebra Groove", "Mystery Dub"), byDuration.map { it.title })

        val byBpmDesc = LibraryQueryEngine.sortTracks(sampleTracks, LibrarySortField.BPM, ascending = false)
        assertEquals(listOf("Zebra Groove", "Ambient Dawn", "Mystery Dub"), byBpmDesc.map { it.title })
    }

    @Test
    fun playlistJsonCodec_roundTripsWithEscapesAndNullMetadata() {
        val json = PlaylistJsonCodec.encodePlaylist("Set \"Luanda\" #1", sampleTracks)
        val decoded = PlaylistJsonCodec.decodePlaylist(json)

        assertEquals("Set \"Luanda\" #1", decoded.name)
        assertEquals(3, decoded.tracks.size)

        val t0 = decoded.tracks[0]
        assertEquals("content://audio/1", t0.uri)
        assertEquals("Zebra Groove", t0.title)
        assertEquals("DJ Alpha", t0.artist)
        assertEquals("Club Nights", t0.album)
        assertEquals(240.0, t0.durationSeconds!!, 1e-2)
        assertEquals(128.0, t0.bpm!!, 1e-2)
        assertEquals("MP3", t0.format)
        assertEquals("zebra_groove.mp3", t0.fileName)
        assertFalse("Imported tracks must be verified via SAF before marked available", t0.available)

        val t2 = decoded.tracks[2]
        assertNull(t2.artist)
        assertNull(t2.album)
        assertNull(t2.durationSeconds)
        assertNull(t2.bpm)
        assertNull(t2.format)
    }

    @Test
    fun findRelinkCandidate_matchesByFileNameThenTitleArtist() {
        val importedFromOtherPhone = LibraryTrack(
            uri = "content://other-device/999",
            title = "Different Tag Title",
            artist = "Someone",
            fileName = "ZEBRA_GROOVE.MP3",
            available = false
        )
        val matchByFile = LibraryQueryEngine.findRelinkCandidate(importedFromOtherPhone, sampleTracks)
        assertNotNull(matchByFile)
        assertEquals("content://audio/1", matchByFile!!.uri)

        val importedByTitleArtist = LibraryTrack(
            uri = "content://other-device/888",
            title = "ambient dawn",
            artist = "solaris",
            fileName = "renamed_copy.wav",
            available = false
        )
        val matchByMeta = LibraryQueryEngine.findRelinkCandidate(importedByTitleArtist, sampleTracks)
        assertNotNull(matchByMeta)
        assertEquals("content://audio/2", matchByMeta!!.uri)

        val unmatched = LibraryTrack(
            uri = "content://other-device/777",
            title = "Totally Missing Track",
            artist = "Unknown",
            fileName = "nope.mp3",
            available = false
        )
        assertNull(LibraryQueryEngine.findRelinkCandidate(unmatched, sampleTracks))
    }

    @Test
    fun id3v2BpmParser_extractsValidTbpmAndReturnsNullWhenAbsent() {
        // Minimal valid ID3v2.3 header + TBPM frame ("124")
        val payload = byteArrayOf(0x00, '1'.code.toByte(), '2'.code.toByte(), '4'.code.toByte())
        val frame = byteArrayOf(
            'T'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(), 'M'.code.toByte(),
            0, 0, 0, payload.size.toByte(),
            0, 0
        ) + payload
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            3, 0, 0,
            0, 0, 0, frame.size.toByte()
        )
        val bpm = AudioMetadataExtractor.parseId3v2BpmFromStream(ByteArrayInputStream(header + frame))
        assertNotNull(bpm)
        assertEquals(124.0, bpm!!, 1e-4)

        // Non-ID3 data returns null (never invented)
        val wavBytes = "RIFF....WAVEfmt ".toByteArray()
        assertNull(AudioMetadataExtractor.parseId3v2BpmFromStream(ByteArrayInputStream(wavBytes)))
    }
}
