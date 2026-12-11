package com.dskilushang.bpmdskstudio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Metadata already extracted by AudioMetadataExtractor / MusicLibraryStore and passed
 * directly into Deck UI state without triggering any repeated audio file inspection.
 */
internal data class DeckTrackMetadata(
    val uri: String? = null,
    val title: String = "Aucun fichier chargé",
    val artist: String? = null,
    val album: String? = null,
    val bpm: Double? = null,
    val format: String? = null,
    val durationSeconds: Double? = null
) {
    fun displayArtist(): String = artist?.takeIf { it.isNotBlank() } ?: ""
    fun displayBpm(): String = DjConsoleMath.formatOptionalBpm(bpm)
    fun displayFormat(): String = format?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: ""

    companion object {
        fun fromLibraryTrack(track: LibraryTrack, fallbackTitle: String? = null, fallbackDuration: Float? = null): DeckTrackMetadata {
            val resolvedTitle = fallbackTitle?.takeIf { it.isNotBlank() }
                ?: track.title.ifBlank { track.fileName.ifBlank { "Piste audio" } }
            val resolvedDuration = track.durationSeconds
                ?: fallbackDuration?.takeIf { it > 0f }?.toDouble()
            return DeckTrackMetadata(
                uri = track.uri,
                title = resolvedTitle,
                artist = track.artist?.takeIf { it.isNotBlank() },
                album = track.album?.takeIf { it.isNotBlank() },
                bpm = track.bpm?.takeIf { it in 40.0..250.0 },
                format = track.format?.takeIf { it.isNotBlank() },
                durationSeconds = resolvedDuration
            )
        }

        fun formatRemainingTime(positionSeconds: Float, durationSeconds: Float): String {
            val safeDur = durationSeconds.coerceAtLeast(0f)
            val remaining = (safeDur - positionSeconds.coerceIn(0f, safeDur)).coerceAtLeast(0f)
            return "-${DjConsoleMath.formatDeckTime(remaining)}"
        }
    }
}

/**
 * Structural Deck state (low-frequency updates: load, play, pause, stop, cue).
 * Playback playhead position lives in [StudioTelemetryState] so the 65 ms audio loop
 * does not trigger full-screen Compose recompositions.
 */
internal data class DeckUiState(
    val metadata: DeckTrackMetadata = DeckTrackMetadata(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val durationSeconds: Float = 0f,
    val cueSeconds: Float = 0f
) {
    /** Backward-compatible title accessor for existing Deck UI consumers. */
    val fileName: String get() = metadata.title
}

/**
 * 3-band EQ + input trim state per Deck.
 */
internal data class DeckEqState(
    val gainDb: Float = 0f,
    val highDb: Float = 0f,
    val midDb: Float = 0f,
    val lowDb: Float = 0f
)

/**
 * Structural Mixer state (user-driven controls and discrete Auto Fade state).
 * High-frequency VU levels, Auto Fade progress and live DSP fade gains live in
 * [StudioTelemetryState] to isolate 65 ms telemetry from structural recompositions.
 */
internal data class MixerConsoleState(
    val deckAVolume: Float = 0.85f,
    val deckBVolume: Float = 0.85f,
    val masterVolume: Float = 0.85f,
    val crossfader: Float = 0.5f,
    val fadeCurve: AutoFadeCurve = AutoFadeCurve.CONSTANT_POWER,
    val fadeDirection: AutoFadeDirection = AutoFadeDirection.A_TO_B,
    val fadeDurationSeconds: Float = DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS,
    val autoFadeActive: Boolean = false,
    val deckAEq: DeckEqState = DeckEqState(),
    val deckBEq: DeckEqState = DeckEqState()
)

/**
 * High-frequency (65 ms) real-time audio telemetry isolated from structural UI state.
 *
 * Components that only need structural state (Library, Playlists, TopBar, Pad layout)
 * never read these properties and therefore do not recompose during playback.
 * Only targeted readouts and Canvas draw scopes observe these snapshot-backed values.
 */
@Stable
internal class StudioTelemetryState {
    var deckAPositionSeconds: Float by mutableFloatStateOf(0f)
    var deckBPositionSeconds: Float by mutableFloatStateOf(0f)

    var deckALevel: Float by mutableFloatStateOf(0f)
    var deckBLevel: Float by mutableFloatStateOf(0f)
    var masterLevel: Float by mutableFloatStateOf(0f)

    var crossfaderLive: Float by mutableFloatStateOf(0.5f)
    var autoFadeProgress: Float by mutableFloatStateOf(0f)
    var appliedFadeGainA: Float by mutableFloatStateOf(0.7071f)
    var appliedFadeGainB: Float by mutableFloatStateOf(0.7071f)

    var samplePadsPlayingMask: Int by mutableIntStateOf(0)

    fun positionForDeck(deckIndex: Int): Float =
        if (deckIndex == 0) deckAPositionSeconds else deckBPositionSeconds

    fun setPositionForDeck(deckIndex: Int, value: Float) {
        val safe = value.coerceAtLeast(0f)
        if (deckIndex == 0) {
            if (deckAPositionSeconds != safe) deckAPositionSeconds = safe
        } else {
            if (deckBPositionSeconds != safe) deckBPositionSeconds = safe
        }
    }

    fun updateLevels(levelA: Float, levelB: Float, master: Float) {
        val safeA = levelA.coerceIn(0f, 1f)
        val safeB = levelB.coerceIn(0f, 1f)
        val safeM = master.coerceIn(0f, 1f)
        if (deckALevel != safeA) deckALevel = safeA
        if (deckBLevel != safeB) deckBLevel = safeB
        if (masterLevel != safeM) masterLevel = safeM
    }

    fun updateFadeTelemetry(
        crossfader: Float,
        progress: Float,
        gainA: Float,
        gainB: Float
    ) {
        val safeX = TelemetryPolicy.clampUnit(crossfader)
        val safeP = TelemetryPolicy.clampUnit(progress)
        val safeA = TelemetryPolicy.clampUnit(gainA)
        val safeB = TelemetryPolicy.clampUnit(gainB)
        if (crossfaderLive != safeX) crossfaderLive = safeX
        if (autoFadeProgress != safeP) autoFadeProgress = safeP
        if (appliedFadeGainA != safeA) appliedFadeGainA = safeA
        if (appliedFadeGainB != safeB) appliedFadeGainB = safeB
    }
}

/**
 * Pure-Kotlin structural-change filter used by the 65 ms engine polling loop so
 * high-frequency telemetry (positions, VU levels, fade progress) never triggers
 * unnecessary structural Compose state updates.
 */
internal object TelemetryPolicy {
    fun clampUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    fun shouldUpdateDeckStructural(
        current: DeckUiState,
        playing: Boolean,
        durationSeconds: Float,
        cueSeconds: Float
    ): Boolean =
        current.playing != playing ||
            current.durationSeconds != durationSeconds ||
            current.cueSeconds != cueSeconds

    fun shouldUpdateMixerStructural(
        current: MixerConsoleState,
        fading: Boolean,
        wasFading: Boolean,
        liveCrossfader: Float
    ): Boolean =
        current.autoFadeActive != fading ||
            (wasFading && !fading && current.crossfader != liveCrossfader)
}
