package com.dskilushang.bpmdskstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SamplePlayerTest {

    @Test
    fun createDefaultPads_initializesNineIndependentEmptyPads() {
        val pads = SamplePadEngineMath.createDefaultPads()
        assertEquals(9, pads.size)
        pads.forEachIndexed { idx, pad ->
            assertEquals(idx, pad.padIndex)
            assertNull(pad.uri)
            assertEquals(SamplePadVisualState.EMPTY, pad.visualState())
            assertEquals(SampleTriggerMode.ONE_SHOT, pad.triggerMode)
            assertEquals(0.85f, pad.volume, 1e-4f)
            assertFalse(pad.hasAssignedSample)
        }
    }

    @Test
    fun padVisualStates_distinguishEmptyLoadingUnavailableReadyAndPlaying() {
        val base = SamplePadConfig(padIndex = 2, uri = "content://audio/horn.wav", title = "Airhorn")
        assertEquals(SamplePadVisualState.READY, base.visualState())
        assertEquals(SamplePadVisualState.PLAYING, base.copy(playing = true).visualState())
        assertEquals(SamplePadVisualState.UNAVAILABLE, base.copy(available = false).visualState())
        assertEquals(SamplePadVisualState.LOADING, base.copy(loading = true).visualState())
        assertEquals(SamplePadVisualState.EMPTY, base.copy(uri = null).visualState())
        assertEquals("Airhorn", base.displayName())
        assertEquals("Vide", SamplePadConfig(padIndex = 0).displayName())
    }

    @Test
    fun decodePlayingMask_tracksAllNinePadsIndependentlyAndSimultaneously() {
        val none = SamplePadEngineMath.decodePlayingMask(0)
        assertEquals(9, none.size)
        assertTrue(none.none { it })

        // Pads 1, 5, 9 playing simultaneously (bits 0, 4, 8)
        val subset = SamplePadEngineMath.decodePlayingMask((1 shl 0) or (1 shl 4) or (1 shl 8))
        assertTrue(subset[0])
        assertFalse(subset[1])
        assertFalse(subset[2])
        assertFalse(subset[3])
        assertTrue(subset[4])
        assertFalse(subset[5])
        assertFalse(subset[6])
        assertFalse(subset[7])
        assertTrue(subset[8])

        // All 9 pads playing simultaneously
        val allNine = SamplePadEngineMath.decodePlayingMask(0b1_1111_1111)
        assertEquals(9, allNine.count { it })
    }

    @Test
    fun samplePadJsonCodec_persistsAndRestoresAllNinePadsWithModesAndVolumes() {
        val initial = SamplePadEngineMath.createDefaultPads().toMutableList()
        initial[0] = SamplePadConfig(
            padIndex = 0,
            uri = "content://media/siren.wav",
            title = "Club \"Siren\"",
            fileName = "siren.wav",
            volume = 0.92f,
            triggerMode = SampleTriggerMode.ONE_SHOT,
            durationSeconds = 2.5
        )
        initial[4] = SamplePadConfig(
            padIndex = 4,
            uri = "content://media/drop.mp3",
            title = "Bass Drop",
            fileName = "drop.mp3",
            volume = 0.65f,
            triggerMode = SampleTriggerMode.HOLD,
            durationSeconds = 4.1
        )
        initial[8] = SamplePadConfig(
            padIndex = 8,
            uri = "content://media/loop_128.flac",
            title = "Perc Loop",
            fileName = "loop_128.flac",
            volume = 0.78f,
            triggerMode = SampleTriggerMode.LOOP,
            durationSeconds = 7.5
        )

        val encoded = SamplePadJsonCodec.encode(initial)
        val decoded = SamplePadJsonCodec.decode(encoded)

        assertEquals(9, decoded.size)
        assertEquals("content://media/siren.wav", decoded[0].uri)
        assertEquals("Club \"Siren\"", decoded[0].title)
        assertEquals(SampleTriggerMode.ONE_SHOT, decoded[0].triggerMode)
        assertEquals(0.92f, decoded[0].volume, 1e-3f)
        assertEquals(2.5, decoded[0].durationSeconds!!, 1e-2)

        assertEquals("content://media/drop.mp3", decoded[4].uri)
        assertEquals(SampleTriggerMode.HOLD, decoded[4].triggerMode)
        assertEquals(0.65f, decoded[4].volume, 1e-3f)

        assertEquals("content://media/loop_128.flac", decoded[8].uri)
        assertEquals(SampleTriggerMode.LOOP, decoded[8].triggerMode)
        assertEquals(0.78f, decoded[8].volume, 1e-3f)

        // Unassigned pads stay cleanly empty
        assertNull(decoded[3].uri)
        assertEquals(SamplePadVisualState.EMPTY, decoded[3].visualState())
    }

    @Test
    fun softClipMasterSample_preservesLinearHeadroomAndPreventsSaturationUnderNinePadPolyphony() {
        // Transparent unity gain below threshold (preserves Deck A/B & Auto Fade)
        for (x in listOf(-0.85f, -0.5f, 0f, 0.42f, 0.85f)) {
            assertEquals("Unity at $x", x, SamplePadEngineMath.softClipMasterSample(x), 1e-6f)
        }

        // Strict saturation protection even when 9 pads + 2 decks sum to +/-11.0
        var prev = -2f
        for (i in -1100..1100) {
            val x = i / 100f
            val y = SamplePadEngineMath.softClipMasterSample(x)
            assertTrue("Bounded at $x (y=$y)", y > -1.0001f && y < 1.0001f)
            assertTrue("Monotonic at $x", y >= prev - 1e-6f)
            assertEquals("Odd symmetry at $x", -y, SamplePadEngineMath.softClipMasterSample(-x), 1e-5f)
            prev = y
        }

        // Non-finite inputs never produce NaN/Inf
        assertEquals(0f, SamplePadEngineMath.softClipMasterSample(Float.NaN), 1e-6f)
        assertEquals(0f, SamplePadEngineMath.softClipMasterSample(Float.POSITIVE_INFINITY), 1e-6f)
    }

    @Test
    fun triggerMode_cyclesAndMapsNativeIdsCleanly() {
        assertEquals(SampleTriggerMode.HOLD, SampleTriggerMode.ONE_SHOT.next())
        assertEquals(SampleTriggerMode.LOOP, SampleTriggerMode.HOLD.next())
        assertEquals(SampleTriggerMode.ONE_SHOT, SampleTriggerMode.LOOP.next())
        assertEquals(SampleTriggerMode.ONE_SHOT, SampleTriggerMode.fromNativeId(0))
        assertEquals(SampleTriggerMode.HOLD, SampleTriggerMode.fromNativeId(1))
        assertEquals(SampleTriggerMode.LOOP, SampleTriggerMode.fromNativeId(2))
        assertEquals(SampleTriggerMode.ONE_SHOT, SampleTriggerMode.fromNativeId(99))
    }
}
