package com.dskilushang.bpmdskstudio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareMath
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
    fun displayArtist(): String = BpmHardwareMath.sanitizeMetadataText(artist) ?: ""
    fun displayBpm(): String = DjConsoleMath.formatOptionalBpm(bpm)
    fun displayFormat(): String = BpmHardwareMath.sanitizeMetadataText(format)?.uppercase(Locale.ROOT) ?: ""

    companion object {
        fun fromLibraryTrack(track: LibraryTrack, fallbackTitle: String? = null, fallbackDuration: Float? = null): DeckTrackMetadata {
            val resolvedTitle = BpmHardwareMath.sanitizeMetadataText(fallbackTitle)
                ?: BpmHardwareMath.sanitizeMetadataText(track.title)
                ?: BpmHardwareMath.sanitizeMetadataText(track.fileName)
                ?: "Piste audio"
            val resolvedDuration = track.durationSeconds
                ?: fallbackDuration?.takeIf { it > 0f }?.toDouble()
            return DeckTrackMetadata(
                uri = track.uri,
                title = resolvedTitle,
                artist = BpmHardwareMath.sanitizeMetadataText(track.artist),
                album = BpmHardwareMath.sanitizeMetadataText(track.album),
                bpm = track.bpm?.takeIf { it in 40.0..250.0 },
                format = BpmHardwareMath.sanitizeMetadataText(track.format),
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
 * Per-deck playlist progression toggles matching BPM Studio Pro's bottom transport bar:
 * - [autoNext] (`->`): advances to the next available track on natural end-of-track
 * - [repeat]: repeats the current track (or wraps the playlist when [autoNext] is active)
 * - [shuffle]: selects a random available playlist track when [autoNext] triggers
 *
 * All three default to OFF so manual DJ playback is never interrupted unexpectedly.
 */
internal data class DeckPlaybackModes(
    val autoNext: Boolean = false,
    val repeat: Boolean = false,
    val shuffle: Boolean = false
)

internal enum class TrackEndActionType {
    NONE,
    REPEAT_CURRENT,
    LOAD_AND_PLAY_TRACK
}

internal data class TrackEndDecision(
    val action: TrackEndActionType = TrackEndActionType.NONE,
    val targetTrack: LibraryTrack? = null
)

/**
 * Pure-Kotlin state machine protecting natural end-of-track detection and playlist
 * track stepping against:
 * - false triggers on manual PAUSE / STOP / CUE / LOAD / SEEK
 * - multiple triggers across 65 ms polling ticks during asynchronous track loading
 * - unavailable or empty playlist tracks
 */
internal object DeckAutoAdvancePolicy {
    const val END_OF_TRACK_MARGIN_SECONDS = 0.35f
    const val MIN_VALID_DURATION_SECONDS = 1.0f
    const val TRACK_PREV_RESTART_THRESHOLD_SECONDS = 2.0f
    const val DEFAULT_SEARCH_STEP_SECONDS = 5.0f

    fun isNaturalTrackEnd(
        wasPlaying: Boolean,
        nowPlaying: Boolean,
        userStoppedOrPaused: Boolean,
        alreadyConsumedForGeneration: Boolean,
        loaded: Boolean,
        loading: Boolean,
        positionSeconds: Float,
        durationSeconds: Float
    ): Boolean {
        if (!wasPlaying || nowPlaying) return false
        if (userStoppedOrPaused || alreadyConsumedForGeneration) return false
        if (!loaded || loading) return false
        if (!durationSeconds.isFinite() || durationSeconds < MIN_VALID_DURATION_SECONDS) return false
        if (!positionSeconds.isFinite()) return false
        return positionSeconds >= (durationSeconds - END_OF_TRACK_MARGIN_SECONDS)
    }

    fun resolveTrackEndAction(
        modes: DeckPlaybackModes,
        currentTrackUri: String?,
        playlistTracks: List<LibraryTrack>,
        randomIndexProvider: (Int) -> Int = { size -> kotlin.random.Random.nextInt(size) }
    ): TrackEndDecision {
        if (modes.repeat && !modes.autoNext) {
            return TrackEndDecision(TrackEndActionType.REPEAT_CURRENT)
        }
        if (!modes.autoNext) {
            return TrackEndDecision(TrackEndActionType.NONE)
        }
        val available = playlistTracks.filter { it.available }
        if (available.isEmpty()) {
            return TrackEndDecision(TrackEndActionType.NONE)
        }
        if (modes.shuffle) {
            val pool = if (available.size >= 2 && currentTrackUri != null) {
                available.filter { it.uri != currentTrackUri }.ifEmpty { available }
            } else {
                available
            }
            val idx = randomIndexProvider(pool.size).coerceIn(0, pool.lastIndex)
            return TrackEndDecision(TrackEndActionType.LOAD_AND_PLAY_TRACK, pool[idx])
        }
        val currentIdx = currentTrackUri?.let { uri -> available.indexOfFirst { it.uri == uri } } ?: -1
        val nextIdx = currentIdx + 1
        return when {
            nextIdx in available.indices ->
                TrackEndDecision(TrackEndActionType.LOAD_AND_PLAY_TRACK, available[nextIdx])
            modes.repeat ->
                TrackEndDecision(TrackEndActionType.LOAD_AND_PLAY_TRACK, available.first())
            else ->
                TrackEndDecision(TrackEndActionType.NONE)
        }
    }

    /**
     * Resolves adjacent track for BPM Studio Pro TRACK Prev (|<) / Next (>|) buttons.
     * Caller checks [shouldRestartCurrentOnPrev] first so tapping |< after 2.0s restarts at 00:00.
     */
    fun shouldRestartCurrentOnPrev(loaded: Boolean, currentPositionSeconds: Float): Boolean =
        loaded && currentPositionSeconds.isFinite() && currentPositionSeconds >= TRACK_PREV_RESTART_THRESHOLD_SECONDS

    fun resolveTrackStep(
        step: Int,
        currentTrackUri: String?,
        playlistTracks: List<LibraryTrack>
    ): LibraryTrack? {
        val available = playlistTracks.filter { it.available }
        if (available.isEmpty()) return null
        val currentIdx = currentTrackUri?.let { uri -> available.indexOfFirst { it.uri == uri } } ?: -1
        return if (step < 0) {
            if (currentIdx > 0) available[currentIdx - 1] else available.last()
        } else {
            if (currentIdx in 0 until available.lastIndex) available[currentIdx + 1] else available.first()
        }
    }

    fun computeSearchPosition(
        currentPositionSeconds: Float,
        durationSeconds: Float,
        deltaSeconds: Float
    ): Float {
        if (!durationSeconds.isFinite() || durationSeconds <= 0f) return 0f
        val safePos = if (currentPositionSeconds.isFinite()) currentPositionSeconds else 0f
        return (safePos + deltaSeconds).coerceIn(0f, durationSeconds)
    }

    fun formatTrackIndex(trackNumber: Int?): String =
        if (trackNumber != null && trackNumber > 0) String.format(Locale.US, "%02d", trackNumber) else "--"
}

/**
 * Structural Deck state (low-frequency updates: load, play, pause, stop, cue, modes).
 * Playback playhead position lives in [StudioTelemetryState] so the 65 ms audio loop
 * does not trigger full-screen Compose recompositions.
 */
internal data class DeckUiState(
    val metadata: DeckTrackMetadata = DeckTrackMetadata(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val durationSeconds: Float = 0f,
    val cueSeconds: Float = 0f,
    val trackNumber: Int? = null,
    val modes: DeckPlaybackModes = DeckPlaybackModes(),
    val loadGenerationId: Long = 0L
) {
    /** Backward-compatible title accessor for existing Deck UI consumers. */
    val fileName: String get() = metadata.title
}

/**
 * 3-band EQ + input trim state per Deck, with authentic BPM Studio Pro ON/bypass switch.
 */
internal data class DeckEqState(
    val gainDb: Float = 0f,
    val highDb: Float = 0f,
    val midDb: Float = 0f,
    val lowDb: Float = 0f,
    val enabled: Boolean = true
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
    val deckAMuted: Boolean = false,
    val deckBMuted: Boolean = false,
    val masterMuted: Boolean = false,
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
