package com.dskilushang.bpmdskstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class DjConsoleMathTest {

    @Test
    fun isAtEndOfTrack_detectsFinishedStreamAndEofThreshold() {
        assertTrue(DjConsoleMath.isAtEndOfTrack(10.0, 200.0, streamFinished = true))
        assertTrue(DjConsoleMath.isAtEndOfTrack(200.0, 200.0, streamFinished = false))
        assertTrue(DjConsoleMath.isAtEndOfTrack(199.96, 200.0, streamFinished = false))
        assertFalse(DjConsoleMath.isAtEndOfTrack(199.5, 200.0, streamFinished = false))
        assertFalse(DjConsoleMath.isAtEndOfTrack(0.0, 0.0, streamFinished = false))
    }

    @Test
    fun clampCuePosition_preventsCueTrappedAtEndOfTrack() {
        assertEquals(0.0, DjConsoleMath.clampCuePosition(-5.0, 180.0), 1e-6)
        assertEquals(42.5, DjConsoleMath.clampCuePosition(42.5, 180.0), 1e-6)
        assertEquals(179.95, DjConsoleMath.clampCuePosition(180.0, 180.0), 1e-6)
        assertEquals(0.0, DjConsoleMath.clampCuePosition(10.0, 0.0), 1e-6)
        assertEquals(0.0, DjConsoleMath.clampCuePosition(Double.NaN, 120.0), 1e-6)
    }

    @Test
    fun formatDeckTime_handlesZeroNegativeNonFiniteAndMinutes() {
        assertEquals("00:00", DjConsoleMath.formatDeckTime(0f))
        assertEquals("00:00", DjConsoleMath.formatDeckTime(-12.5f))
        assertEquals("00:00", DjConsoleMath.formatDeckTime(Float.NaN))
        assertEquals("00:00", DjConsoleMath.formatDeckTime(Float.POSITIVE_INFINITY))
        assertEquals("00:59", DjConsoleMath.formatDeckTime(59.9f))
        assertEquals("03:25", DjConsoleMath.formatDeckTime(205.2f))
    }

    @Test
    fun formatDb_formatsPositiveNegativeAndZero() {
        assertEquals("0dB", DjConsoleMath.formatDb(0f))
        assertEquals("+6dB", DjConsoleMath.formatDb(6.2f))
        assertEquals("-12dB", DjConsoleMath.formatDb(-11.8f))
    }

    @Test
    fun equalPowerGains_preservesPowerAcrossCrossfader() {
        val (aLeft, bLeft) = DjConsoleMath.equalPowerGains(0f)
        assertEquals(1f, aLeft, 1e-4f)
        assertEquals(0f, bLeft, 1e-4f)

        val (aCenter, bCenter) = DjConsoleMath.equalPowerGains(0.5f)
        val expectedCenter = (sqrt(2.0) / 2.0).toFloat()
        assertEquals(expectedCenter, aCenter, 1e-4f)
        assertEquals(expectedCenter, bCenter, 1e-4f)
        assertTrue((aCenter * aCenter + bCenter * bCenter) in 0.999f..1.001f)

        val (aRight, bRight) = DjConsoleMath.equalPowerGains(1f)
        assertEquals(0f, aRight, 1e-4f)
        assertEquals(1f, bRight, 1e-4f)
    }

    @Test
    fun moveItem_reordersWithinBoundsWithoutCorruptingList() {
        val tracks = listOf("A", "B", "C")
        assertEquals(listOf("B", "A", "C"), DjConsoleMath.moveItem(tracks, 1, -1))
        assertEquals(listOf("A", "C", "B"), DjConsoleMath.moveItem(tracks, 1, 1))
        assertEquals(tracks, DjConsoleMath.moveItem(tracks, 0, -1))
        assertEquals(tracks, DjConsoleMath.moveItem(tracks, 2, 1))
        assertEquals(tracks, DjConsoleMath.moveItem(tracks, 5, 1))
    }
}
