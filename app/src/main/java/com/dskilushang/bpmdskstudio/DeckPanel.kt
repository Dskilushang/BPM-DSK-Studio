package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
        state.playing -> "PLAY"
        state.loaded -> "READY"
        else -> "EMPTY"
    }
    val statusAccent = when {
        state.loading -> BpmHardwareColors.LedAmber
        state.playing -> BpmHardwareColors.LedGreen
        state.loaded -> accent
        else -> BpmHardwareColors.SilkscreenSubtle
    }

    val artistText = state.metadata.displayArtist()
    val bpmValueText = state.metadata.bpm?.takeIf { it.isFinite() && it > 0.0 }?.roundToInt()?.toString() ?: "--"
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
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (!compact) {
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
                                    color = if (bpmValueText != "--") BpmHardwareColors.LcdBpmRed else BpmHardwareColors.SilkscreenDisabled,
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
                                    accent = BpmHardwareColors.SilkscreenDisabled,
                                    active = false,
                                    enabled = false,
                                    compact = compact,
                                    onClick = {},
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

                // RIGHT PITCH COLUMN (Authentic BPM Studio Pro — strictly disabled until JUCE Pitch DSP exists)
                BpmPitchDisabledColumn(
                    deckIndex = deckIndex,
                    deckTag = deckTag,
                    width = pitchColumnWidth,
                    expanded = !compact && metrics.estimatedDeckWidthDp >= 330f,
                    dense = denseVertical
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
private fun BpmPitchDisabledColumn(
    deckIndex: Int,
    deckTag: String,
    width: Dp,
    expanded: Boolean,
    dense: Boolean
) {
    val metrics = LocalConsoleMetrics.current
    val dirArrow = if (deckIndex == 0) TempoDecksIcons.ArrowRight else TempoDecksIcons.ArrowLeft
    val keyH = if (dense) 16.dp else 19.dp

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
                    DeckSectionMicroLabel("PITCH", disabled = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        DisabledMicroKey("ON", keyH, Modifier.testTag("${deckTag}_pitch_on").weight(1f))
                        DisabledMicroIconKey(dirArrow, keyH, Modifier.weight(1f))
                    }
                    DeckSectionMicroLabel("P.BEND", disabled = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        DisabledMicroKey("-", keyH, Modifier.weight(1f))
                        DisabledMicroKey("+", keyH, Modifier.weight(1f))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "0%",
                        color = BpmHardwareColors.SilkscreenDisabled,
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
                        DisabledMicroKey("A", keyH, Modifier.testTag("${deckTag}_pitch_a").weight(1f))
                        DisabledMicroKey("B", keyH, Modifier.testTag("${deckTag}_pitch_b").weight(1f))
                        DisabledMicroKey("C", keyH, Modifier.testTag("${deckTag}_pitch_c").weight(1f))
                    }
                    TempoVerticalFader(
                        value = 0.5f,
                        accent = BpmHardwareColors.SilkscreenDisabled,
                        onValueChange = {},
                        resetValue = 0.5f,
                        enabled = false,
                        centerDetent = true,
                        modifier = Modifier
                            .testTag("${deckTag}_pitch_fader")
                            .weight(1f)
                            .width(28.dp)
                    )
                }
            }
            DisabledMicroKey(
                label = "TEMPO",
                height = if (dense) 17.dp else 20.dp,
                modifier = Modifier
                    .testTag("${deckTag}_tempo")
                    .fillMaxWidth()
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                DisabledMicroKey("A", keyH, Modifier.testTag("${deckTag}_pitch_a").weight(1f))
                DisabledMicroKey("B", keyH, Modifier.testTag("${deckTag}_pitch_b").weight(1f))
                DisabledMicroKey("C", keyH, Modifier.testTag("${deckTag}_pitch_c").weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                DisabledMicroKey("ON", keyH, Modifier.testTag("${deckTag}_pitch_on").weight(1.2f))
                DisabledMicroIconKey(dirArrow, keyH, Modifier.weight(0.8f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                DisabledMicroKey("-", keyH, Modifier.weight(1f))
                DisabledMicroKey("+", keyH, Modifier.weight(1f))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TempoVerticalFader(
                    value = 0.5f,
                    accent = BpmHardwareColors.SilkscreenDisabled,
                    onValueChange = {},
                    resetValue = 0.5f,
                    enabled = false,
                    centerDetent = true,
                    modifier = Modifier
                        .testTag("${deckTag}_pitch_fader")
                        .fillMaxHeight()
                        .width(24.dp)
                )
            }
            DisabledMicroKey(
                label = if (width < 52.dp) "TMP" else "TEMPO",
                height = keyH,
                modifier = Modifier
                    .testTag("${deckTag}_tempo")
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DisabledMicroKey(
    label: String,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier
            .height(height)
            .bpmBeveledKeycap(
                topColor = BpmHardwareColors.KeyDisabledTop,
                midColor = BpmHardwareColors.KeyDisabledTop,
                bottomColor = BpmHardwareColors.KeyDisabledBottom,
                cornerRadius = 3.dp,
                enabled = false
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = BpmHardwareColors.SilkscreenDisabled,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun DisabledMicroIconKey(
    icon: ImageVector,
    height: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(height)
            .bpmBeveledKeycap(
                topColor = BpmHardwareColors.KeyDisabledTop,
                midColor = BpmHardwareColors.KeyDisabledTop,
                bottomColor = BpmHardwareColors.KeyDisabledBottom,
                cornerRadius = 3.dp,
                enabled = false
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = BpmHardwareColors.SilkscreenDisabled,
            modifier = Modifier.size(10.dp)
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
@Composable
private fun DeckMetallicSphereButton(
    label: String,
    accent: Color,
    active: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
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
