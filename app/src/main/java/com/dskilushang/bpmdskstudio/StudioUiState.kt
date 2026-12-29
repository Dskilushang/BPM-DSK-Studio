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

internal enum class DeckSyncRole {
    NONE,
    MASTER,
    SLAVE
}

/**
 * Structural Deck state (low-frequency updates: load, play, pause, stop, cue, modes, sync role).
 * Playback playhead position & beat phase telemetry live in [StudioTelemetryState] so the 65 ms
 * audio loop does not trigger full-screen Compose recompositions.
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
    val loadGenerationId: Long = 0L,
    val pitchEnabled: Boolean = false,
    val pitchPercent: Float = 0f,
    val pitchBendDirection: Int = 0,
    val masterTempo: Boolean = false,
    val syncRole: DeckSyncRole = DeckSyncRole.NONE,
    val syncLocked: Boolean = false,
    val syncMultiplier: Double = 1.0,
    val firstBeatSeconds: Double = 0.0,
    val bpmConfidence: Double = 0.0,
    val hotCuesSeconds: List<Float?> = listOf(null, null, null),
    val loopInSeconds: Float? = null,
    val loopOutSeconds: Float? = null,
    val loopActive: Boolean = false
) {
    /** Backward-compatible title accessor for existing Deck UI consumers. */
    val fileName: String get() = metadata.title

    fun effectiveBpm(): Double? =
        DjConsoleMath.computeEffectiveBpm(metadata.bpm, pitchEnabled, pitchPercent)

    fun isBpmAmbiguous(): Boolean =
        loaded && metadata.bpm != null && bpmConfidence in 0.0001..DjConsoleMath.MIN_BEAT_SYNC_CONFIDENCE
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
    val deckAPfl: Boolean = false,
    val deckBPfl: Boolean = false,
    val samplePfl: Boolean = false,
    val masterAgcEnabled: Boolean = false,
    val autoFadeAutoStartDeck: Boolean = false,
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
    var deckAPreEqPeak: Float by mutableFloatStateOf(0f)
    var deckBPreEqPeak: Float by mutableFloatStateOf(0f)
    var deckAPreFaderPeak: Float by mutableFloatStateOf(0f)
    var deckBPreFaderPeak: Float by mutableFloatStateOf(0f)
    var sampleMixLevel: Float by mutableFloatStateOf(0f)
    var masterPreLimiterPeak: Float by mutableFloatStateOf(0f)
    var masterLevel: Float by mutableFloatStateOf(0f)
    var masterLimiterGrDb: Float by mutableFloatStateOf(0f)

    var crossfaderLive: Float by mutableFloatStateOf(0.5f)
    var autoFadeProgress: Float by mutableFloatStateOf(0f)
    var appliedFadeGainA: Float by mutableFloatStateOf(0.7071f)
    var appliedFadeGainB: Float by mutableFloatStateOf(0.7071f)

    var samplePadsPlayingMask: Int by mutableIntStateOf(0)
    var recordingDurationSeconds: Float by mutableFloatStateOf(0f)

    // High-frequency beatgrid phase & sync offset telemetry (isolated from structural Deck state)
    var deckABeatPhase: Float by mutableFloatStateOf(0f)
    var deckBBeatPhase: Float by mutableFloatStateOf(0f)
    var deckAPhaseErrorBeats: Float by mutableFloatStateOf(0f)
    var deckBPhaseErrorBeats: Float by mutableFloatStateOf(0f)
    var deckAPhaseErrorMs: Float by mutableFloatStateOf(0f)
    var deckBPhaseErrorMs: Float by mutableFloatStateOf(0f)

    fun beatPhaseForDeck(deckIndex: Int): Float =
        if (deckIndex == 0) deckABeatPhase else deckBBeatPhase

    fun phaseErrorBeatsForDeck(deckIndex: Int): Float =
        if (deckIndex == 0) deckAPhaseErrorBeats else deckBPhaseErrorBeats

    fun phaseErrorMsForDeck(deckIndex: Int): Float =
        if (deckIndex == 0) deckAPhaseErrorMs else deckBPhaseErrorMs

    fun updateSyncTelemetry(
        phaseA: Float,
        phaseB: Float,
        errBeatsA: Float,
        errBeatsB: Float,
        errMsA: Float,
        errMsB: Float
    ) {
        val safePA = TelemetryPolicy.clampUnit(phaseA)
        val safePB = TelemetryPolicy.clampUnit(phaseB)
        val safeEA = if (errBeatsA.isFinite()) errBeatsA.coerceIn(-0.5f, 0.5f) else 0f
        val safeEB = if (errBeatsB.isFinite()) errBeatsB.coerceIn(-0.5f, 0.5f) else 0f
        val safeMsA = if (errMsA.isFinite()) errMsA.coerceIn(-999f, 999f) else 0f
        val safeMsB = if (errMsB.isFinite()) errMsB.coerceIn(-999f, 999f) else 0f
        if (deckABeatPhase != safePA) deckABeatPhase = safePA
        if (deckBBeatPhase != safePB) deckBBeatPhase = safePB
        if (deckAPhaseErrorBeats != safeEA) deckAPhaseErrorBeats = safeEA
        if (deckBPhaseErrorBeats != safeEB) deckBPhaseErrorBeats = safeEB
        if (deckAPhaseErrorMs != safeMsA) deckAPhaseErrorMs = safeMsA
        if (deckBPhaseErrorMs != safeMsB) deckBPhaseErrorMs = safeMsB
    }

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

    fun updateLevels(
        levelA: Float,
        levelB: Float,
        master: Float,
        preFaderPeakA: Float = 0f,
        preFaderPeakB: Float = 0f,
        sampleLevel: Float = 0f,
        limiterGrDb: Float = 0f,
        preEqPeakA: Float = 0f,
        preEqPeakB: Float = 0f,
        masterPreLimPeak: Float = 0f
    ) {
        val safeA = TelemetryPolicy.clampUnit(levelA)
        val safeB = TelemetryPolicy.clampUnit(levelB)
        val safeM = TelemetryPolicy.clampUnit(master)
        val safePreEqA = TelemetryPolicy.clampPeak(preEqPeakA)
        val safePreEqB = TelemetryPolicy.clampPeak(preEqPeakB)
        val safePreA = TelemetryPolicy.clampPeak(preFaderPeakA)
        val safePreB = TelemetryPolicy.clampPeak(preFaderPeakB)
        val safeSample = TelemetryPolicy.clampUnit(sampleLevel)
        val safePreLim = TelemetryPolicy.clampPeak(masterPreLimPeak)
        val safeGr = if (limiterGrDb.isFinite()) limiterGrDb.coerceIn(-48f, 0f) else 0f
        if (deckALevel != safeA) deckALevel = safeA
        if (deckBLevel != safeB) deckBLevel = safeB
        if (masterLevel != safeM) masterLevel = safeM
        if (deckAPreEqPeak != safePreEqA) deckAPreEqPeak = safePreEqA
        if (deckBPreEqPeak != safePreEqB) deckBPreEqPeak = safePreEqB
        if (deckAPreFaderPeak != safePreA) deckAPreFaderPeak = safePreA
        if (deckBPreFaderPeak != safePreB) deckBPreFaderPeak = safePreB
        if (sampleMixLevel != safeSample) sampleMixLevel = safeSample
        if (masterPreLimiterPeak != safePreLim) masterPreLimiterPeak = safePreLim
        if (masterLimiterGrDb != safeGr) masterLimiterGrDb = safeGr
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

    fun clampPeak(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 8f) else 0f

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

/**
 * Pure-Kotlin effective native values computed from [MixerConsoleState] so engine
 * initialization and restart strictly preserve channel mute and EQ bypass states.
 */
internal data class EffectiveNativeMixerValues(
    val deckAVolume: Float,
    val deckBVolume: Float,
    val masterVolume: Float,
    val deckAGainDb: Float,
    val deckBGainDb: Float,
    val deckALowDb: Float,
    val deckAMidDb: Float,
    val deckAHighDb: Float,
    val deckBLowDb: Float,
    val deckBMidDb: Float,
    val deckBHighDb: Float
)

internal fun MixerConsoleState.toEffectiveNativeValues(): EffectiveNativeMixerValues =
    EffectiveNativeMixerValues(
        deckAVolume = if (deckAMuted) 0f else deckAVolume,
        deckBVolume = if (deckBMuted) 0f else deckBVolume,
        masterVolume = if (masterMuted) 0f else masterVolume,
        deckAGainDb = deckAEq.gainDb,
        deckBGainDb = deckBEq.gainDb,
        deckALowDb = if (deckAEq.enabled) deckAEq.lowDb else 0f,
        deckAMidDb = if (deckAEq.enabled) deckAEq.midDb else 0f,
        deckAHighDb = if (deckAEq.enabled) deckAEq.highDb else 0f,
        deckBLowDb = if (deckBEq.enabled) deckBEq.lowDb else 0f,
        deckBMidDb = if (deckBEq.enabled) deckBEq.midDb else 0f,
        deckBHighDb = if (deckBEq.enabled) deckBEq.highDb else 0f
    )

/**
 * Structured cancellation reasons for AutoFade lifecycle diagnostics.
 */
internal enum class AutoFadeCancelReason(val code: String) {
    USER_STOP("USER_STOP"),
    MANUAL_CROSSFADER_OVERRIDE("MANUAL_CROSSFADER_OVERRIDE"),
    SUPERSEDED_BY_NEW_COMMAND("SUPERSEDED_BY_NEW_COMMAND"),
    ALREADY_AT_TARGET("ALREADY_AT_TARGET")
}

/**
 * Pure-Kotlin lifecycle tracker generating deterministic diagnostic messages for
 * AutoFade start, 25/50/75% progress milestones, natural completion, and explicit
 * cancellations (manual override, stop button, superseded second command, already at target).
 */
internal class AutoFadeDiagnosticTracker {
    private var active: Boolean = false
    private var direction: AutoFadeDirection = AutoFadeDirection.A_TO_B
    private var curve: AutoFadeCurve = AutoFadeCurve.CONSTANT_POWER
    private var durationSeconds: Float = 8f
    private var lastLoggedMilestone: Int = 0

    data class StartOutcome(
        val shouldStartEngine: Boolean,
        val logEvents: List<String>
    )

    fun onStartCommand(
        newDirection: AutoFadeDirection,
        newCurve: AutoFadeCurve,
        newDurationSeconds: Float,
        currentCrossfader: Float
    ): StartOutcome {
        val events = mutableListOf<String>()
        val targetX = newDirection.targetCrossfader
        val clampedX = TelemetryPolicy.clampUnit(currentCrossfader)
        val (gA, gB) = DjConsoleMath.evaluateFadeCurve(newCurve, clampedX)

        if (active) {
            events += formatCancel(
                reason = AutoFadeCancelReason.SUPERSEDED_BY_NEW_COMMAND,
                x = clampedX,
                gainA = gA,
                gainB = gB
            )
            active = false
        }

        if (kotlin.math.abs(targetX - clampedX) < 0.005f) {
            events += "AutoFade SKIP motif=${AutoFadeCancelReason.ALREADY_AT_TARGET.code} dir=${newDirection.shortLabel} x=${fmt2(clampedX)} gA=${pct(gA)} gB=${pct(gB)}"
            lastLoggedMilestone = 0
            return StartOutcome(shouldStartEngine = false, logEvents = events)
        }

        active = true
        direction = newDirection
        curve = newCurve
        durationSeconds = newDurationSeconds
        lastLoggedMilestone = 0
        events += "AutoFade START dir=${newDirection.shortLabel} curve=${newCurve.shortLabel} dur=${fmt1(newDurationSeconds)}s x=${fmt2(clampedX)}->${fmt2(targetX)} gA=${pct(gA)} gB=${pct(gB)}"
        return StartOutcome(shouldStartEngine = true, logEvents = events)
    }

    fun onCancel(reason: AutoFadeCancelReason, currentCrossfader: Float, gainA: Float, gainB: Float): String? {
        if (!active && reason != AutoFadeCancelReason.USER_STOP) {
            return null
        }
        active = false
        lastLoggedMilestone = 0
        return formatCancel(reason, currentCrossfader, gainA, gainB)
    }

    fun onTelemetryTick(
        engineFading: Boolean,
        crossfader: Float,
        progress: Float,
        gainA: Float,
        gainB: Float
    ): List<String> {
        if (!active) return emptyList()
        val events = mutableListOf<String>()
        val safeX = TelemetryPolicy.clampUnit(crossfader)
        val safeP = TelemetryPolicy.clampUnit(progress)
        val safeA = TelemetryPolicy.clampUnit(gainA)
        val safeB = TelemetryPolicy.clampUnit(gainB)

        if (engineFading) {
            val milestone = when {
                safeP >= 0.75f -> 75
                safeP >= 0.50f -> 50
                safeP >= 0.25f -> 25
                else -> 0
            }
            if (milestone > lastLoggedMilestone) {
                lastLoggedMilestone = milestone
                events += "AutoFade PROGRESS ${milestone}% dir=${direction.shortLabel} curve=${curve.shortLabel} x=${fmt2(safeX)} gA=${pct(safeA)} gB=${pct(safeB)}"
            }
        } else {
            active = false
            lastLoggedMilestone = 0
            events += "AutoFade COMPLETE dir=${direction.shortLabel} curve=${curve.shortLabel} dur=${fmt1(durationSeconds)}s x=${fmt2(safeX)} gA=${pct(safeA)} gB=${pct(safeB)}"
        }
        return events
    }

    fun isTrackingActive(): Boolean = active

    private fun formatCancel(
        reason: AutoFadeCancelReason,
        x: Float,
        gainA: Float,
        gainB: Float
    ): String =
        "AutoFade CANCEL motif=${reason.code} dir=${direction.shortLabel} curve=${curve.shortLabel} x=${fmt2(TelemetryPolicy.clampUnit(x))} gA=${pct(TelemetryPolicy.clampUnit(gainA))} gB=${pct(TelemetryPolicy.clampUnit(gainB))}"

    private fun fmt2(v: Float): String = String.format(java.util.Locale.US, "%.2f", v)
    private fun fmt1(v: Float): String = String.format(java.util.Locale.US, "%.1f", v)
    private fun pct(v: Float): String = "${kotlin.math.round(v * 100f).toInt()}%"
}

/**
 * Pure-Kotlin forensic DSP diagnostic formatter ensuring every EQ/GAIN change and
 * stage-by-stage peak telemetry snapshot is logged consistently in LOGS.
 */
internal object DspDiagnosticFormatter {
    fun formatEqParamChange(
        deckIndex: Int,
        paramName: String,
        requestedDb: Float,
        eqState: DeckEqState,
        nativeGainDb: Float,
        nativeLowDb: Float,
        nativeMidDb: Float,
        nativeHighDb: Float
    ): String {
        val deckLabel = if (deckIndex == 0) "A" else "B"
        val eqFlag = if (eqState.enabled) "ON" else "OFF"
        return String.format(
            Locale.US,
            "EQ Deck %s %s=%+.1fdB | ui[eq=%s G=%+.1f L=%+.1f M=%+.1f H=%+.1f] native[G=%+.1f L=%+.1f M=%+.1f H=%+.1f]",
            deckLabel,
            paramName,
            requestedDb,
            eqFlag,
            eqState.gainDb,
            eqState.lowDb,
            eqState.midDb,
            eqState.highDb,
            nativeGainDb,
            nativeLowDb,
            nativeMidDb,
            nativeHighDb
        )
    }

    fun formatStageAuditSnapshot(
        deckAEq: DeckEqState,
        deckBEq: DeckEqState,
        preEqA: Float,
        postEqA: Float,
        postFaderA: Float,
        preEqB: Float,
        postEqB: Float,
        postFaderB: Float,
        samplePeak: Float,
        preLimMaster: Float,
        postLimMaster: Float,
        limiterGrDb: Float,
        nanCount: Long,
        clipCount: Long
    ): String = String.format(
        Locale.US,
        "DSP audit: A[eq=%s G=%+.1f L=%+.1f M=%+.1f H=%+.1f preEQ=%.2f postEQ=%.2f fdr=%.2f] " +
            "B[eq=%s G=%+.1f L=%+.1f M=%+.1f H=%+.1f preEQ=%.2f postEQ=%.2f fdr=%.2f] " +
            "SMP=%.2f MSTR[preLim=%.2f postLim=%.2f limGR=%.1fdB] err[nan=%d clip=%d]",
        if (deckAEq.enabled) "ON" else "OFF",
        deckAEq.gainDb, deckAEq.lowDb, deckAEq.midDb, deckAEq.highDb,
        preEqA, postEqA, postFaderA,
        if (deckBEq.enabled) "ON" else "OFF",
        deckBEq.gainDb, deckBEq.lowDb, deckBEq.midDb, deckBEq.highDb,
        preEqB, postEqB, postFaderB,
        samplePeak,
        preLimMaster, postLimMaster, limiterGrDb,
        nanCount, clipCount
    )
}
