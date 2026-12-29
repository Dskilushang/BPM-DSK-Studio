package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.components.TempoStatusBadge
import com.dskilushang.bpmdskstudio.ui.components.TempoVerticalFader
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import com.dskilushang.bpmdskstudio.ui.theme.bpmBeveledKeycap
import com.dskilushang.bpmdskstudio.ui.theme.bpmBrushedFaceplate
import com.dskilushang.bpmdskstudio.ui.theme.bpmMetallicSphere
import com.dskilushang.bpmdskstudio.ui.theme.bpmRecessedLcd
import kotlin.math.roundToInt

/**
 * Module 1 — Faithful ALCATECH BPM Studio Pro Original Deck (`PLAYER A` / `PLAYER B`)
 * with brushed Silver / Titanium faceplate, recessed deep-navy LCD, 3D beveled keycaps,
 * iconic crimson RED CUE & emerald GREEN PLAY-PAUSE pads, metallic TIME/LOOP spheres,
 * and calibrated PITCH column (strictly disabled until native pitch DSP exists).
 */
@Composable
internal fun DeckPanel(
    deckIndex: Int,
    title: String,
    state: DeckUiState,
    positionProvider: () -> Float,
    accent: Color,
    hasPlaylistTracks: Boolean,
    workspaceOpen: Boolean,
    onSeek: (Float) -> Unit,
    onLoad: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onCue: () -> Unit,
    onCup: () -> Unit,
    onTrackPrev: () -> Unit,
    onTrackNext: () -> Unit,
    onSearchBack: () -> Unit,
    onSearchForward: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onTogglePitch: () -> Unit = {},
    onPitchPercentChange: (Float) -> Unit = {},
    onPitchBendChange: (Int) -> Unit = {},
    onToggleMasterTempo: () -> Unit = {},
    onSyncBpm: () -> Unit = {},
    onSetMasterDeck: () -> Unit = {},
    onCycleSyncSafetyLimit: () -> Unit = {},
    syncSafetyLimit: DjConsoleMath.SyncSafetyLimit = DjConsoleMath.SyncSafetyLimit.EXTENDED_50,
    referenceBpm: Double? = null,
    phaseErrorBeatsProvider: () -> Float = { 0f },
    phaseErrorMsProvider: () -> Float = { 0f },
    onTriggerHotCue: (Int) -> Unit = {},
    onClearHotCue: (Int) -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onClearLoop: () -> Unit = {},
    levelProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val compact = metrics.isCompact
    val denseVertical = compact && workspaceOpen
    val deckTag = if (deckIndex == 0) "deck_a" else "deck_b"
    var showRemainingTime by remember { mutableStateOf(false) }

    val statusLabel = when {
        state.loading -> "LOAD…"
        state.playing && state.loopActive -> "LOOP"
        state.playing -> "PLAY"
        state.loaded -> "READY"
        else -> "EMPTY"
    }
    val statusAccent = when {
        state.loading -> BpmHardwareColors.LedAmber
        state.playing && state.loopActive -> BpmHardwareColors.LcdCurveCyan
        state.playing -> BpmHardwareColors.LedGreen
        state.loaded -> accent
        else -> BpmHardwareColors.SilkscreenSubtle
    }

    val artistText = state.metadata.displayArtist()
    val effectiveBpm = state.effectiveBpm()
    val bpmValueText = effectiveBpm?.takeIf { it.isFinite() && it > 0.0 }?.let { bpm ->
        if (state.syncLocked || state.pitchEnabled) {
            String.format(java.util.Locale.US, "%.1f", bpm)
        } else {
            bpm.roundToInt().toString()
        }
    } ?: "--"
    val refBpmText = referenceBpm?.takeIf { it.isFinite() && it > 0.0 }?.let {
        String.format(java.util.Locale.US, "%.1f", it)
    }
    val syncBadgeText = when {
        state.syncLocked && state.isBpmAmbiguous() -> "BPM?"
        state.syncLocked && state.syncMultiplier < 0.75 -> "SYNC 1:2"
        state.syncLocked && state.syncMultiplier > 1.5 -> "SYNC 2:1"
        state.syncLocked -> "LOCK"
        state.isBpmAmbiguous() -> "BPM?"
        else -> null
    }
    val roleLabel = when (state.syncRole) {
        DeckSyncRole.MASTER -> if (compact) "MST" else "MASTER"
        DeckSyncRole.SLAVE -> if (compact) "SLV" else "SLAVE"
        DeckSyncRole.NONE -> "MST"
    }
    val roleAccent = when (state.syncRole) {
        DeckSyncRole.MASTER -> BpmHardwareColors.LcdAmber
        DeckSyncRole.SLAVE -> BpmHardwareColors.LcdCurveCyan
        DeckSyncRole.NONE -> BpmHardwareColors.SilkscreenSubtle
    }
    val formatText = state.metadata.displayFormat()
    val trackIndexText = DeckAutoAdvancePolicy.formatTrackIndex(state.trackNumber)
    val pitchColumnWidth = when {
        !compact && metrics.estimatedDeckWidthDp >= 340f -> 104.dp
        !compact -> 86.dp
        metrics.estimatedDeckWidthDp >= 245f -> 56.dp
        else -> 46.dp
    }

    Column(
        modifier = modifier
            .testTag("${deckTag}_panel")
            .fillMaxHeight()
            .bpmBrushedFaceplate(
                cornerRadius = 6.dp,
                activeAccent = if (state.playing) BpmHardwareColors.LedGreen.copy(alpha = 0.78f) else null
            )
    ) {
        // Metallic channel identification strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (state.playing) BpmHardwareColors.LedGreen else accent.copy(alpha = 0.65f))
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 5.dp else metrics.panelPaddingHorizontalDp.dp,
                    vertical = if (denseVertical) 3.dp else (metrics.panelPaddingVerticalDp - 1f).coerceAtLeast(3f).dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (denseVertical) 2.dp else TempoDecksSpacing.Xs)
        ) {
            // Engraved Metallic Deck Header: PLAYER A/B + LOAD + STOP + Hardware Status LED
            val hdrBtnH = if (denseVertical) 20.dp else 23.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = title,
                        color = BpmHardwareColors.LcdAmber,
                        fontSize = if (denseVertical) 10.5.sp else metrics.labelFontSp.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.7.sp,
                        maxLines = 1
                    )
                    TempoActionButton(
                        label = "LOAD",
                        accent = BpmHardwareColors.LcdAmber,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.FolderOpen,
                        iconSize = 10.dp,
                        enabled = !state.loading,
                        height = hdrBtnH,
                        horizontalPadding = if (compact) 4.dp else 6.dp,
                        onClick = onLoad,
                        modifier = Modifier.testTag("${deckTag}_load")
                    )
                    TempoActionButton(
                        label = if (compact) "" else "STOP",
                        accent = BpmHardwareColors.LedRed,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.Stop,
                        iconSize = 9.dp,
                        enabled = state.loaded && !state.loading,
                        height = hdrBtnH,
                        horizontalPadding = if (compact) 5.dp else 6.dp,
                        onClick = onStop,
                        modifier = Modifier.testTag("${deckTag}_stop")
                    )
                    TempoActionButton(
                        label = roleLabel,
                        accent = roleAccent,
                        style = TempoButtonStyle.PILL,
                        active = state.syncRole != DeckSyncRole.NONE,
                        enabled = state.loaded && !state.loading,
                        height = hdrBtnH,
                        horizontalPadding = if (compact) 4.dp else 6.dp,
                        onClick = onSetMasterDeck,
                        modifier = Modifier.testTag("${deckTag}_master_role")
                    )
                }
                TempoStatusBadge(
                    label = statusLabel,
                    accent = statusAccent,
                    active = state.playing || state.loading || state.loaded,
                    showLed = true
                )
            }

            // Exact BPM Studio Pro 2-Column Body: Recessed LCD + Transport (left) | PITCH Column (right)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else TempoDecksSpacing.Sm)
            ) {
                // LEFT MAIN DECK COLUMN
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(if (denseVertical) 2.dp else TempoDecksSpacing.Xs)
                ) {
                    // 1. Authentic BPM Studio Pro Recessed Deep-Navy LCD
                    Column(
                        modifier = Modifier
                            .testTag("${deckTag}_lcd")
                            .fillMaxWidth()
                            .bpmRecessedLcd(
                                cornerRadius = 4.dp,
                                borderColor = if (state.playing) BpmHardwareColors.LcdCurveBlue.copy(alpha = 0.72f) else BpmHardwareColors.LcdBorderOuter
                            )
                            .padding(
                                horizontal = if (compact) 5.dp else TempoDecksSpacing.Sm,
                                vertical = if (denseVertical) 2.dp else 4.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (denseVertical) 1.dp else 2.dp)
                    ) {
                        // Top LCD telemetry row: TRACK | ELAPSED/REMAINING | BPM (classic amber legends + crisp digits)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = if (compact) "TRK" else "TRACK",
                                    color = BpmHardwareColors.LcdAmber,
                                    fontSize = metrics.microFontSp.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = trackIndexText,
                                    color = BpmHardwareColors.LcdDigits,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = metrics.microFontSp.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1
                                )
                            }

                            DeckTimeReadout(
                                positionProvider = positionProvider,
                                durationSeconds = state.durationSeconds,
                                showRemaining = showRemainingTime,
                                dense = denseVertical,
                                onToggleMode = { showRemainingTime = !showRemainingTime }
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (syncBadgeText != null) {
                                    Text(
                                        text = syncBadgeText,
                                        color = if (state.isBpmAmbiguous()) BpmHardwareColors.LedAmber else BpmHardwareColors.LedGreen,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = (metrics.microFontSp - 0.5f).coerceAtLeast(7f).sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1
                                    )
                                }
                                if (refBpmText != null && state.syncRole == DeckSyncRole.SLAVE && !compact) {
                                    Text(
                                        text = "REF $refBpmText",
                                        color = BpmHardwareColors.LcdCurveCyan,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = (metrics.microFontSp - 0.5f).coerceAtLeast(7f).sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                } else if (!compact) {
                                    Text(
                                        text = "BPM",
                                        color = BpmHardwareColors.LcdAmber,
                                        fontSize = metrics.microFontSp.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = bpmValueText,
                                    color = if (bpmValueText != "--") {
                                        if (state.syncLocked) BpmHardwareColors.LedGreen else BpmHardwareColors.LcdBpmRed
                                    } else {
                                        BpmHardwareColors.SilkscreenDisabled
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = metrics.microFontSp.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1
                                )
                            }
                        }

                        // Metadata + CUE Readout
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val titleSummary = buildString {
                                append(state.metadata.title)
                                if (artistText.isNotEmpty()) {
                                    append(" · ")
                                    append(artistText)
                                }
                                if (!compact) {
                                    val album = state.metadata.album?.takeIf { it.isNotBlank() }
                                    if (album != null) {
                                        append(" · ")
                                        append(album)
                                    }
                                }
                                if (formatText.isNotEmpty() && !denseVertical) {
                                    append(" · ")
                                    append(formatText)
                                }
                            }
                            Text(
                                text = titleSummary,
                                color = if (state.loaded) BpmHardwareColors.LcdDigits else BpmHardwareColors.SilkscreenDisabled,
                                fontSize = if (denseVertical) metrics.microFontSp.sp else metrics.bodyFontSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp)
                            )
                            Text(
                                text = "C ${DjConsoleMath.formatDeckTime(state.cueSeconds)}",
                                color = if (state.cueSeconds > 0f) BpmHardwareColors.LcdBpmRed else BpmHardwareColors.SilkscreenDisabled,
                                fontFamily = FontFamily.Monospace,
                                fontSize = metrics.microFontSp.sp,
                                fontWeight = if (state.cueSeconds > 0f) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }

                        // Live rhythmic Beat-Phase Offset strip (visible when Slave or comparing to Master)
                        if (state.loaded && referenceBpm != null && state.syncRole != DeckSyncRole.MASTER) {
                            DeckPhaseOffsetStrip(
                                phaseErrorBeatsProvider = phaseErrorBeatsProvider,
                                phaseErrorMsProvider = phaseErrorMsProvider,
                                syncLocked = state.syncLocked,
                                refBpmText = if (compact) refBpmText else null,
                                dense = denseVertical,
                                modifier = Modifier
                                    .testTag("${deckTag}_phase_meter")
                                    .fillMaxWidth()
                            )
                        }

                        // Authentic BPM Studio Pro LCD bottom live level strip (draw-phase only)
                        DeckLcdLevelStrip(
                            levelProvider = levelProvider,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (denseVertical) 3.dp else 5.dp)
                        )
                    }

                    // 2. Authentic BPM Studio Pro 2-Row Transport Matrix
                    val showSubLabels = !denseVertical
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else TempoDecksSpacing.Xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Col A: TRACK (|< >|) over SEARCH (<< >>)
                        Column(
                            modifier = Modifier
                                .weight(1.08f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(if (denseVertical) 2.dp else 3.dp)
                        ) {
                            if (showSubLabels) {
                                DeckSectionMicroLabel("TRACK")
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                DeckTransportIconPad(
                                    icon = TempoDecksIcons.SkipPrevious,
                                    contentDescription = "Piste précédente",
                                    enabled = (hasPlaylistTracks || state.loaded) && !state.loading,
                                    onClick = onTrackPrev,
                                    modifier = Modifier
                                        .testTag("${deckTag}_track_prev")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                DeckTransportIconPad(
                                    icon = TempoDecksIcons.SkipNext,
                                    contentDescription = "Piste suivante",
                                    enabled = hasPlaylistTracks && !state.loading,
                                    onClick = onTrackNext,
                                    modifier = Modifier
                                        .testTag("${deckTag}_track_next")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            if (showSubLabels) {
                                DeckSectionMicroLabel("SEARCH")
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                DeckTransportIconPad(
                                    icon = TempoDecksIcons.FastRewind,
                                    contentDescription = "Reculer 5 secondes",
                                    enabled = state.loaded && !state.loading,
                                    onClick = onSearchBack,
                                    modifier = Modifier
                                        .testTag("${deckTag}_search_back")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                DeckTransportIconPad(
                                    icon = TempoDecksIcons.FastForward,
                                    contentDescription = "Avancer 5 secondes",
                                    enabled = state.loaded && !state.loading,
                                    onClick = onSearchForward,
                                    modifier = Modifier
                                        .testTag("${deckTag}_search_fwd")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }

                        // Col B: Metallic round TIME / LOOP* spheres over dark steel CUP (CUE-PLAY)
                        Column(
                            modifier = Modifier
                                .weight(0.92f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(if (denseVertical) 2.dp else 3.dp)
                        ) {
                            if (showSubLabels) {
                                DeckSectionMicroLabel("TIME · LOOP")
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DeckMetallicSphereButton(
                                    label = "T",
                                    accent = BpmHardwareColors.LedAmber,
                                    active = showRemainingTime,
                                    enabled = true,
                                    compact = compact,
                                    onClick = { showRemainingTime = !showRemainingTime },
                                    modifier = Modifier
                                        .testTag("${deckTag}_time")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                DeckMetallicSphereButton(
                                    label = "L",
                                    accent = if (state.loopActive) BpmHardwareColors.LedGreen else BpmHardwareColors.LcdCurveCyan,
                                    active = state.loopActive,
                                    enabled = state.loaded && !state.loading,
                                    compact = compact,
                                    onClick = onToggleLoop,
                                    onLongClick = onClearLoop,
                                    modifier = Modifier
                                        .testTag("${deckTag}_loop")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            if (showSubLabels) {
                                DeckSectionMicroLabel("CUE-PLAY")
                            }
                            DeckCupHardwareKey(
                                enabled = state.loaded && !state.loading,
                                compact = compact,
                                onClick = onCup,
                                modifier = Modifier
                                    .testTag("${deckTag}_cup")
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }

                        // Col C: Iconic 3D Beveled CRIMSON RED CUE Keycap (2-row BPM Studio Pro height)
                        Column(
                            modifier = Modifier
                                .weight(0.90f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (showSubLabels) {
                                DeckSectionMicroLabel("CUE")
                            }
                            // Authentic hardware CUE LED bar directly above keycap
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (state.cueSeconds > 0f && state.loaded) BpmHardwareColors.LedRed else BpmHardwareColors.LedOff)
                            )
                            DeckCueRedPad(
                                active = state.cueSeconds > 0f,
                                enabled = state.loaded && !state.loading,
                                compact = compact,
                                onClick = onCue,
                                modifier = Modifier
                                    .testTag("${deckTag}_cue")
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }

                        // Col D: Iconic 3D Beveled EMERALD GREEN PLAY-PAUSE Keycap (2-row BPM Studio Pro height)
                        Column(
                            modifier = Modifier
                                .weight(1.12f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (showSubLabels) {
                                DeckSectionMicroLabel("PLAY-PAUSE")
                            }
                            // Authentic hardware PLAY green LED bar directly above keycap
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (state.playing) BpmHardwareColors.LedGreen else BpmHardwareColors.LedOff)
                            )
                            DeckPlayPauseGreenPad(
                                playing = state.playing,
                                enabled = state.loaded && !state.loading,
                                onClick = { if (state.playing) onPause() else onPlay() },
                                modifier = Modifier
                                    .testTag("${deckTag}_play_pause")
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }
                    }

                    // 3. Bottom Strip: Metallic Position Seekbar + Auto-Next (->) / Repeat / SHUFFLE
                    val modeBtnH = if (denseVertical) 20.dp else 23.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        TempoHorizontalSlider(
                            valueProvider = {
                                positionProvider().coerceIn(0f, state.durationSeconds.coerceAtLeast(0.01f))
                            },
                            valueRange = 0f..state.durationSeconds.coerceAtLeast(0.01f),
                            accent = BpmHardwareColors.LcdCurveBlue,
                            markerValue = if (state.loaded) state.cueSeconds else null,
                            enabled = state.loaded && state.durationSeconds > 0f,
                            onValueChange = onSeek,
                            modifier = Modifier
                                .testTag("${deckTag}_seekbar")
                                .weight(1f)
                                .height(if (denseVertical) 19.dp else metrics.sliderHeightDp.dp)
                        )
                        DeckModeIconToggle(
                            icon = TempoDecksIcons.ArrowRight,
                            contentDescription = "Auto-Next",
                            active = state.modes.autoNext,
                            height = modeBtnH,
                            onClick = onToggleAutoNext,
                            modifier = Modifier.testTag("${deckTag}_mode_autonext")
                        )
                        DeckModeIconToggle(
                            icon = TempoDecksIcons.Repeat,
                            contentDescription = "Repeat",
                            active = state.modes.repeat,
                            height = modeBtnH,
                            onClick = onToggleRepeat,
                            modifier = Modifier.testTag("${deckTag}_mode_repeat")
                        )
                        TempoActionButton(
                            label = if (compact) "SHF" else "SHUFFLE",
                            accent = BpmHardwareColors.LedGreen,
                            style = TempoButtonStyle.PILL,
                            active = state.modes.shuffle,
                            height = modeBtnH,
                            horizontalPadding = if (compact) 4.dp else 6.dp,
                            onClick = onToggleShuffle,
                            modifier = Modifier.testTag("${deckTag}_mode_shuffle")
                        )
                    }
                }

                // RIGHT PITCH, HOT CUES (A/B/C), SYNC & MASTER TEMPO COLUMN (100% Real JUCE DSP)
                BpmPitchActiveColumn(
                    deckIndex = deckIndex,
                    deckTag = deckTag,
                    state = state,
                    accent = accent,
                    width = pitchColumnWidth,
                    expanded = !compact && metrics.estimatedDeckWidthDp >= 330f,
                    dense = denseVertical,
                    syncSafetyLimit = syncSafetyLimit,
                    onTogglePitch = onTogglePitch,
                    onPitchPercentChange = onPitchPercentChange,
                    onPitchBendChange = onPitchBendChange,
                    onToggleMasterTempo = onToggleMasterTempo,
                    onSyncBpm = onSyncBpm,
                    onCycleSyncSafetyLimit = onCycleSyncSafetyLimit,
                    onTriggerHotCue = onTriggerHotCue,
                    onClearHotCue = onClearHotCue
                )
            }
        }
    }
}

/**
 * Draw-phase mini horizontal level strip inside the BPM Studio Pro Deck LCD.
 */
@Composable
private fun DeckLcdLevelStrip(
    levelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val level = levelProvider().coerceIn(0f, 1f)
        val segments = 20
        val gap = 1.5.dp.toPx()
        val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(1.5f)
        val lit = (level * segments + 0.3f).toInt().coerceIn(0, segments)
        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val color = when {
                i >= lit -> BpmHardwareColors.LcdSpectrumIdle
                i >= 17 -> BpmHardwareColors.LedRed
                i >= 13 -> BpmHardwareColors.LedAmber
                else -> BpmHardwareColors.LcdCurveBlue
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }
    }
}

@Composable
private fun DeckPhaseOffsetStrip(
    phaseErrorBeatsProvider: () -> Float,
    phaseErrorMsProvider: () -> Float,
    syncLocked: Boolean,
    refBpmText: String?,
    dense: Boolean,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val errBeats = phaseErrorBeatsProvider().coerceIn(-0.5f, 0.5f)
    val errMs = phaseErrorMsProvider()
    val inPhase = kotlin.math.abs(errBeats) <= 0.04f
    val dotColor = when {
        inPhase && syncLocked -> BpmHardwareColors.LedGreen
        inPhase -> BpmHardwareColors.LcdCurveCyan
        kotlin.math.abs(errBeats) <= 0.14f -> BpmHardwareColors.LedAmber
        else -> BpmHardwareColors.LedRed
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (refBpmText != null) {
            Text(
                text = "REF $refBpmText",
                color = BpmHardwareColors.LcdCurveCyan,
                fontFamily = FontFamily.Monospace,
                fontSize = (metrics.microFontSp - 1f).coerceAtLeast(6.5f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(if (dense) 4.dp else 5.dp)
        ) {
            val midX = size.width * 0.5f
            drawRoundRect(
                color = BpmHardwareColors.LcdTrackOff,
                topLeft = Offset(0f, size.height * 0.25f),
                size = Size(size.width, size.height * 0.5f),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
            // Center 0 ms beat-lock reference tick
            drawLine(
                color = BpmHardwareColors.LcdAmber.copy(alpha = 0.85f),
                start = Offset(midX, 0f),
                end = Offset(midX, size.height),
                strokeWidth = 1.dp.toPx()
            )
            // Live phase offset marker (-0.5..+0.5 beat mapped to left..right)
            val normPos = (0.5f + errBeats).coerceIn(0.04f, 0.96f)
            val markerX = normPos * size.width
            drawCircle(
                color = dotColor,
                radius = (size.height * 0.5f).coerceAtLeast(2.dp.toPx()),
                center = Offset(markerX, size.height * 0.5f)
            )
        }
        Text(
            text = DjConsoleMath.formatPhaseOffsetMs(errMs),
            color = dotColor,
            fontFamily = FontFamily.Monospace,
            fontSize = (metrics.microFontSp - 1f).coerceAtLeast(6.5f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BpmPitchActiveColumn(
    deckIndex: Int,
    deckTag: String,
    state: DeckUiState,
    accent: Color,
    width: Dp,
    expanded: Boolean,
    dense: Boolean,
    syncSafetyLimit: DjConsoleMath.SyncSafetyLimit,
    onTogglePitch: () -> Unit,
    onPitchPercentChange: (Float) -> Unit,
    onPitchBendChange: (Int) -> Unit,
    onToggleMasterTempo: () -> Unit,
    onSyncBpm: () -> Unit,
    onCycleSyncSafetyLimit: () -> Unit,
    onTriggerHotCue: (Int) -> Unit,
    onClearHotCue: (Int) -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val keyH = if (dense) 16.dp else 19.dp
    val faderRange = if (kotlin.math.abs(state.pitchPercent) > DjConsoleMath.PITCH_RANGE_PERCENT) {
        ((syncSafetyLimit.maxRatio - 1f) * 100f).coerceAtLeast(DjConsoleMath.PITCH_RANGE_PERCENT)
    } else {
        DjConsoleMath.PITCH_RANGE_PERCENT
    }
    val faderNorm = DjConsoleMath.pitchPercentToFader(state.pitchPercent, faderRange)
    val pitchText = DjConsoleMath.formatPitchPercent(state.pitchPercent, state.pitchEnabled)
    val hcLabels = listOf("A", "B", "C")
    val deckReady = state.loaded && !state.loading
    val syncAccent = if (state.syncLocked) BpmHardwareColors.LedGreen else accent

    Column(
        modifier = Modifier
            .testTag("${deckTag}_pitch_zone")
            .width(width)
            .fillMaxHeight()
            .clip(RoundedCornerShape(4.dp))
            .background(BpmHardwareColors.TitaniumDeep.copy(alpha = 0.72f))
            .border(1.dp, BpmHardwareColors.RimDark, RoundedCornerShape(4.dp))
            .padding(horizontal = 3.dp, vertical = if (dense) 2.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (expanded) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DeckSectionMicroLabel("PITCH", disabled = false)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        HardwareMicroKey(
                            label = "ON",
                            height = keyH,
                            active = state.pitchEnabled,
                            accent = BpmHardwareColors.LedGreen,
                            enabled = true,
                            onClick = onTogglePitch,
                            modifier = Modifier.testTag("${deckTag}_pitch_on").weight(1f)
                        )
                        HardwareMicroKey(
                            label = "SYNC",
                            height = keyH,
                            active = state.syncLocked,
                            accent = syncAccent,
                            enabled = deckReady,
                            onClick = onSyncBpm,
                            onLongClick = onCycleSyncSafetyLimit,
                            modifier = Modifier.testTag("${deckTag}_pitch_sync").weight(1.15f)
                        )
                    }
                    DeckSectionMicroLabel("P.BEND", disabled = false)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        HardwareMomentaryBendKey(
                            label = "-",
                            height = keyH,
                            active = state.pitchBendDirection < 0,
                            accent = BpmHardwareColors.LcdAmber,
                            enabled = deckReady,
                            onPressedChange = { pressed -> onPitchBendChange(if (pressed) -1 else 0) },
                            modifier = Modifier.testTag("${deckTag}_pitch_bend_down").weight(1f)
                        )
                        HardwareMomentaryBendKey(
                            label = "+",
                            height = keyH,
                            active = state.pitchBendDirection > 0,
                            accent = BpmHardwareColors.LcdAmber,
                            enabled = deckReady,
                            onPressedChange = { pressed -> onPitchBendChange(if (pressed) +1 else 0) },
                            modifier = Modifier.testTag("${deckTag}_pitch_bend_up").weight(1f)
                        )
                    }
                    HardwareMicroKey(
                        label = syncSafetyLimit.shortLabel,
                        height = if (dense) 14.dp else 16.dp,
                        active = syncSafetyLimit != DjConsoleMath.SyncSafetyLimit.STANDARD_16,
                        accent = BpmHardwareColors.LcdAmber,
                        enabled = true,
                        onClick = onCycleSyncSafetyLimit,
                        modifier = Modifier.testTag("${deckTag}_sync_range").fillMaxWidth()
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = pitchText,
                        color = if (state.syncLocked) BpmHardwareColors.LedGreen else if (state.pitchEnabled) accent else BpmHardwareColors.SilkscreenSubtle,
                        fontFamily = FontFamily.Monospace,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        for (slot in 0..2) {
                            val isSet = state.hotCuesSeconds.getOrNull(slot) != null
                            HardwareMicroKey(
                                label = hcLabels[slot],
                                height = keyH,
                                active = isSet,
                                accent = accent,
                                enabled = deckReady,
                                onClick = { onTriggerHotCue(slot) },
                                onLongClick = { onClearHotCue(slot) },
                                modifier = Modifier.testTag("${deckTag}_pitch_${hcLabels[slot].lowercase()}").weight(1f)
                            )
                        }
                    }
                    TempoVerticalFader(
                        value = faderNorm,
                        accent = if (state.syncLocked) BpmHardwareColors.LedGreen else if (state.pitchEnabled) accent else BpmHardwareColors.SilkscreenSubtle,
                        onValueChange = { norm -> onPitchPercentChange(DjConsoleMath.faderToPitchPercent(norm, faderRange)) },
                        resetValue = 0.5f,
                        enabled = true,
                        centerDetent = true,
                        modifier = Modifier
                            .testTag("${deckTag}_pitch_fader")
                            .weight(1f)
                            .width(28.dp)
                    )
                }
            }
            HardwareMicroKey(
                label = "TEMPO",
                height = if (dense) 17.dp else 20.dp,
                active = state.masterTempo,
                accent = BpmHardwareColors.LcdCurveCyan,
                enabled = true,
                onClick = onToggleMasterTempo,
                modifier = Modifier
                    .testTag("${deckTag}_tempo")
                    .fillMaxWidth()
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                for (slot in 0..2) {
                    val isSet = state.hotCuesSeconds.getOrNull(slot) != null
                    HardwareMicroKey(
                        label = hcLabels[slot],
                        height = keyH,
                        active = isSet,
                        accent = accent,
                        enabled = deckReady,
                        onClick = { onTriggerHotCue(slot) },
                        onLongClick = { onClearHotCue(slot) },
                        modifier = Modifier.testTag("${deckTag}_pitch_${hcLabels[slot].lowercase()}").weight(1f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                HardwareMicroKey(
                    label = "ON",
                    height = keyH,
                    active = state.pitchEnabled,
                    accent = BpmHardwareColors.LedGreen,
                    enabled = true,
                    onClick = onTogglePitch,
                    modifier = Modifier.testTag("${deckTag}_pitch_on").weight(0.85f)
                )
                HardwareMicroKey(
                    label = if (width < 52.dp) "SYN" else "SYNC",
                    height = keyH,
                    active = state.syncLocked,
                    accent = syncAccent,
                    enabled = deckReady,
                    onClick = onSyncBpm,
                    onLongClick = onCycleSyncSafetyLimit,
                    modifier = Modifier.testTag("${deckTag}_pitch_sync").weight(1.15f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                HardwareMomentaryBendKey(
                    label = "-",
                    height = keyH,
                    active = state.pitchBendDirection < 0,
                    accent = BpmHardwareColors.LcdAmber,
                    enabled = deckReady,
                    onPressedChange = { pressed -> onPitchBendChange(if (pressed) -1 else 0) },
                    modifier = Modifier.testTag("${deckTag}_pitch_bend_down").weight(1f)
                )
                HardwareMomentaryBendKey(
                    label = "+",
                    height = keyH,
                    active = state.pitchBendDirection > 0,
                    accent = BpmHardwareColors.LcdAmber,
                    enabled = deckReady,
                    onPressedChange = { pressed -> onPitchBendChange(if (pressed) +1 else 0) },
                    modifier = Modifier.testTag("${deckTag}_pitch_bend_up").weight(1f)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TempoVerticalFader(
                    value = faderNorm,
                    accent = if (state.syncLocked) BpmHardwareColors.LedGreen else if (state.pitchEnabled) accent else BpmHardwareColors.SilkscreenSubtle,
                    onValueChange = { norm -> onPitchPercentChange(DjConsoleMath.faderToPitchPercent(norm, faderRange)) },
                    resetValue = 0.5f,
                    enabled = true,
                    centerDetent = true,
                    modifier = Modifier
                        .testTag("${deckTag}_pitch_fader")
                        .fillMaxHeight()
                        .width(24.dp)
                )
            }
            HardwareMicroKey(
                label = if (width < 52.dp) "TMP" else "TEMPO",
                height = keyH,
                active = state.masterTempo,
                accent = BpmHardwareColors.LcdCurveCyan,
                enabled = true,
                onClick = onToggleMasterTempo,
                modifier = Modifier
                    .testTag("${deckTag}_tempo")
                    .fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HardwareMicroKey(
    label: String,
    height: Dp,
    active: Boolean,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier
            .height(height)
            .bpmBeveledKeycap(
                topColor = when {
                    !enabled -> BpmHardwareColors.KeyDisabledTop
                    active -> accent.copy(alpha = 0.34f)
                    else -> BpmHardwareColors.KeySilverTop
                },
                midColor = when {
                    !enabled -> BpmHardwareColors.KeyDisabledTop
                    active -> accent.copy(alpha = 0.24f)
                    else -> BpmHardwareColors.KeySilverMid
                },
                bottomColor = when {
                    !enabled -> BpmHardwareColors.KeyDisabledBottom
                    active -> accent.copy(alpha = 0.16f)
                    else -> BpmHardwareColors.KeySilverBottom
                },
                cornerRadius = 3.dp,
                borderColor = if (active && enabled) accent else BpmHardwareColors.RimDark,
                enabled = enabled
            )
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> BpmHardwareColors.SilkscreenDisabled
                active -> accent
                else -> BpmHardwareColors.SilkscreenText
            },
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun HardwareMicroIconKey(
    icon: ImageVector,
    contentDescription: String,
    height: Dp,
    active: Boolean,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(height)
            .bpmBeveledKeycap(
                topColor = if (enabled) BpmHardwareColors.KeySilverTop else BpmHardwareColors.KeyDisabledTop,
                midColor = if (enabled) BpmHardwareColors.KeySilverMid else BpmHardwareColors.KeyDisabledTop,
                bottomColor = if (enabled) BpmHardwareColors.KeySilverBottom else BpmHardwareColors.KeyDisabledBottom,
                cornerRadius = 3.dp,
                borderColor = if (active && enabled) accent else BpmHardwareColors.RimDark,
                enabled = enabled
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> BpmHardwareColors.SilkscreenDisabled
                active -> accent
                else -> BpmHardwareColors.SilkscreenText
            },
            modifier = Modifier.size(10.dp)
        )
    }
}

@Composable
private fun HardwareMomentaryBendKey(
    label: String,
    height: Dp,
    active: Boolean,
    accent: Color,
    enabled: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier
            .height(height)
            .bpmBeveledKeycap(
                topColor = when {
                    !enabled -> BpmHardwareColors.KeyDisabledTop
                    active -> accent.copy(alpha = 0.36f)
                    else -> BpmHardwareColors.KeySilverTop
                },
                midColor = when {
                    !enabled -> BpmHardwareColors.KeyDisabledTop
                    active -> accent.copy(alpha = 0.24f)
                    else -> BpmHardwareColors.KeySilverMid
                },
                bottomColor = when {
                    !enabled -> BpmHardwareColors.KeyDisabledBottom
                    active -> accent.copy(alpha = 0.16f)
                    else -> BpmHardwareColors.KeySilverBottom
                },
                cornerRadius = 3.dp,
                borderColor = if (active && enabled) accent else BpmHardwareColors.RimDark,
                enabled = enabled
            )
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onPressedChange(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        onPressedChange(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> BpmHardwareColors.SilkscreenDisabled
                active -> accent
                else -> BpmHardwareColors.SilkscreenText
            },
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun DeckSectionMicroLabel(
    text: String,
    disabled: Boolean = false
) {
    val metrics = LocalConsoleMetrics.current
    Text(
        text = text,
        color = if (disabled) BpmHardwareColors.SilkscreenDisabled else BpmHardwareColors.SilkscreenSubtle,
        fontSize = metrics.microFontSp.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun DeckTransportIconPad(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .bpmBeveledKeycap(
                topColor = BpmHardwareColors.KeySilverTop,
                midColor = BpmHardwareColors.KeySilverMid,
                bottomColor = BpmHardwareColors.KeySilverBottom,
                cornerRadius = 4.dp,
                pressed = pressed,
                enabled = enabled
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) Color.White else BpmHardwareColors.SilkscreenDisabled,
            modifier = Modifier.size(13.dp)
        )
    }
}

/**
 * Authentic round 3D brushed-silver sphere button for BPM Studio Pro TIME & LOOP switches.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeckMetallicSphereButton(
    label: String,
    accent: Color,
    active: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier.combinedClickable(
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClick
        ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 21.dp else 25.dp)
                .bpmMetallicSphere(active = active, enabled = enabled, accent = accent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (!enabled) {
                    BpmHardwareColors.SilkscreenDisabled
                } else if (active) {
                    BpmHardwareColors.ChassisBg
                } else {
                    Color.White
                },
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DeckCupHardwareKey(
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .bpmBeveledKeycap(
                topColor = BpmHardwareColors.CupSteelTop,
                midColor = BpmHardwareColors.CupSteelMid,
                bottomColor = BpmHardwareColors.CupSteelBottom,
                cornerRadius = 4.dp,
                pressed = pressed,
                enabled = enabled
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "CUP",
            color = if (enabled) Color.White else BpmHardwareColors.SilkscreenDisabled,
            fontSize = if (compact) metrics.labelFontSp.sp else metrics.bodyFontSp.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.5.sp,
            maxLines = 1
        )
    }
}

/**
 * Iconic ALCATECH BPM Studio Pro 3D Beveled Crimson Red CUE Keycap.
 */
@Composable
private fun DeckCueRedPad(
    active: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .bpmBeveledKeycap(
                topColor = if (enabled) BpmHardwareColors.CueRedTop else BpmHardwareColors.CueRedDisabledTop,
                midColor = if (enabled) BpmHardwareColors.CueRedMid else BpmHardwareColors.CueRedDisabledTop,
                bottomColor = if (enabled) BpmHardwareColors.CueRedBottom else BpmHardwareColors.CueRedDisabledBottom,
                bevelHighlight = BpmHardwareColors.CueRedBevel.copy(alpha = if (active) 0.9f else 0.65f),
                borderColor = if (active && enabled) BpmHardwareColors.CueRedBevel else BpmHardwareColors.RimDark,
                cornerRadius = 4.dp,
                pressed = pressed,
                enabled = enabled
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "CUE",
            color = if (enabled) Color.White else BpmHardwareColors.SilkscreenDisabled,
            fontSize = if (compact) metrics.labelFontSp.sp else metrics.bodyFontSp.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp,
            maxLines = 1
        )
    }
}

/**
 * Iconic ALCATECH BPM Studio Pro 3D Beveled Emerald Green PLAY-PAUSE Keycap.
 */
@Composable
private fun DeckPlayPauseGreenPad(
    playing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .bpmBeveledKeycap(
                topColor = if (enabled) BpmHardwareColors.PlayGreenTop else BpmHardwareColors.PlayGreenDisabledTop,
                midColor = if (enabled) BpmHardwareColors.PlayGreenMid else BpmHardwareColors.PlayGreenDisabledTop,
                bottomColor = if (enabled) BpmHardwareColors.PlayGreenBottom else BpmHardwareColors.PlayGreenDisabledBottom,
                bevelHighlight = BpmHardwareColors.PlayGreenBevel.copy(alpha = if (playing) 0.95f else 0.68f),
                borderColor = if (playing && enabled) BpmHardwareColors.PlayGreenBevel else BpmHardwareColors.RimDark,
                cornerRadius = 4.dp,
                pressed = pressed,
                enabled = enabled
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TempoDecksIcons.PlayPause,
            contentDescription = if (playing) "Pause" else "Play",
            tint = if (enabled) Color.White else BpmHardwareColors.SilkscreenDisabled,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun DeckModeIconToggle(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier = modifier
            .height(height)
            .width(height + 4.dp)
            .bpmBeveledKeycap(
                topColor = BpmHardwareColors.KeySilverTop,
                midColor = BpmHardwareColors.KeySilverMid,
                bottomColor = BpmHardwareColors.KeySilverBottom,
                borderColor = if (active) BpmHardwareColors.LedGreen else BpmHardwareColors.RimDark,
                cornerRadius = 3.dp,
                pressed = pressed,
                enabled = true
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)
    ) {
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(if (active) BpmHardwareColors.LedGreen else BpmHardwareColors.LedOff)
        )
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) BpmHardwareColors.LedGreen else BpmHardwareColors.SilkscreenText,
            modifier = Modifier.size(11.dp)
        )
    }
}

/**
 * Leaf composable reading 65 ms [positionProvider] so only this readout recomposes during playback.
 * Tap toggles between ELAPSED and REMAINING. Turns red during the final 10 seconds (classic BPM Studio Pro cue).
 */
@Composable
private fun DeckTimeReadout(
    positionProvider: () -> Float,
    durationSeconds: Float,
    showRemaining: Boolean,
    dense: Boolean,
    onToggleMode: () -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val pos = positionProvider()
    val remainingSec = (durationSeconds - pos).coerceAtLeast(0f)
    val endWarning = durationSeconds > 12f && pos > 0f && remainingSec <= 10f
    val primary = if (showRemaining) {
        DeckTrackMetadata.formatRemainingTime(pos, durationSeconds)
    } else {
        DjConsoleMath.formatDeckTime(pos)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.clickable(onClick = onToggleMode)
    ) {
        Text(
            text = if (showRemaining) "REM" else "ELP",
            color = BpmHardwareColors.LcdAmber,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = "$primary/${DjConsoleMath.formatDeckTime(durationSeconds)}",
            color = if (endWarning) BpmHardwareColors.LcdBpmRed else BpmHardwareColors.LcdDigits,
            fontFamily = FontFamily.Monospace,
            fontSize = if (dense) 11.sp else metrics.readoutFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
