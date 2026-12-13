package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import kotlin.math.roundToInt

/**
 * Faithful BPM Studio Pro Deck Panel (`PLAYER A` / `PLAYER B`) styled exclusively
 * with Tempo Decks visual identity tokens.
 *
 * Functional blueprint (exact BPM Studio Pro grouping & hierarchy):
 * - Header: PLAYER A/B + LOAD + STOP + live LED status badge
 * - Left main column:
 *   1. Recessed LCD: TRACK index, ELAPSED/REMAIN toggle, BPM, title/artist/album/format, CUE
 *   2. 2-row Transport Matrix: TRACK (|< / >|) + SEARCH (<< / >>), TIME / LOOP*, CUP,
 *      tall CUE pad, tall PLAY-PAUSE pad
 *   3. Bottom Seekbar with CUE marker + Auto-Next (->), Repeat, SHUFFLE switches
 * - Right PITCH column:
 *   A / B / C range keys, ON + ->/<-, PITCH BEND -/+, vertical 0% fader, TEMPO
 *   (strictly disabled until native JUCE pitch/tempo DSP exists — never deceptive).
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
        state.loading -> TempoDecksColors.DeckAAccent
        state.playing -> TempoDecksColors.SuccessAccent
        state.loaded -> accent
        else -> TempoDecksColors.TextSubtle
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
            .clip(RoundedCornerShape(TempoDecksRadii.Lg))
            .background(TempoDecksColors.PanelSurface)
            .border(
                width = if (state.playing) 1.5.dp else 1.dp,
                color = if (state.playing) accent.copy(alpha = 0.78f) else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Lg)
            )
    ) {
        // Signature Tempo Decks top accent rail
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (state.playing) accent else accent.copy(alpha = 0.35f))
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
            // Deck Header: PLAYER A/B + LOAD + STOP + Status LED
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
                        color = accent,
                        fontSize = if (denseVertical) 10.5.sp else metrics.labelFontSp.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                        maxLines = 1
                    )
                    TempoActionButton(
                        label = "LOAD",
                        accent = accent,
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
                        accent = TempoDecksColors.DangerAccent,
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

            // Faithful BPM Studio Pro 2-column body: Main LCD + Transport (left) | PITCH column (right)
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
                    // 1. BPM Studio Pro Recessed LCD (TRACK | ELAPSED/REMAIN | BPM + DSK Metadata)
                    Column(
                        modifier = Modifier
                            .testTag("${deckTag}_lcd")
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
                            .background(TempoDecksColors.LcdBg)
                            .border(
                                width = 1.dp,
                                color = if (state.playing) accent.copy(alpha = 0.40f) else TempoDecksColors.LcdBorder,
                                shape = RoundedCornerShape(TempoDecksRadii.Sm)
                            )
                            .padding(
                                horizontal = if (compact) 5.dp else TempoDecksSpacing.Sm,
                                vertical = if (denseVertical) 2.dp else 4.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (denseVertical) 1.dp else 2.dp)
                    ) {
                        // Top LCD telemetry row: TRACK | ELAPSED/REMAIN | BPM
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
                                    text = "TRK",
                                    color = TempoDecksColors.TextHint,
                                    fontSize = metrics.microFontSp.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = trackIndexText,
                                    color = accent,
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
                                accent = accent,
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
                                        color = TempoDecksColors.TextHint,
                                        fontSize = metrics.microFontSp.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = bpmValueText,
                                    color = if (bpmValueText != "--") accent else TempoDecksColors.TextHint,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = metrics.microFontSp.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1
                                )
                            }
                        }

                        // DSK Track Metadata + CUE Readout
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
                                color = if (state.loaded) TempoDecksColors.TextPrimary else TempoDecksColors.TextHint,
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
                                color = if (state.cueSeconds > 0f) TempoDecksColors.DangerAccent else TempoDecksColors.TextHint,
                                fontFamily = FontFamily.Monospace,
                                fontSize = metrics.microFontSp.sp,
                                fontWeight = if (state.cueSeconds > 0f) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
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
                                .weight(1.10f)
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
                                    accent = accent,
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
                                    accent = accent,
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
                                    accent = accent,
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
                                    accent = accent,
                                    enabled = state.loaded && !state.loading,
                                    onClick = onSearchForward,
                                    modifier = Modifier
                                        .testTag("${deckTag}_search_fwd")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }

                        // Col B: TIME / LOOP* over CUP (CUE-PLAY)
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
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DeckRoundIndicatorButton(
                                    label = "T",
                                    accent = accent,
                                    active = showRemainingTime,
                                    enabled = true,
                                    onClick = { showRemainingTime = !showRemainingTime },
                                    modifier = Modifier
                                        .testTag("${deckTag}_time")
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                DeckRoundIndicatorButton(
                                    label = "L",
                                    accent = TempoDecksColors.TextDisabled,
                                    active = false,
                                    enabled = false,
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
                            DeckTallTextPad(
                                label = "CUP",
                                accent = accent,
                                active = false,
                                enabled = state.loaded && !state.loading,
                                compact = compact,
                                onClick = onCup,
                                modifier = Modifier
                                    .testTag("${deckTag}_cup")
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }

                        // Col C: Tall CUE Pad (2-row BPM Studio Pro height)
                        Column(
                            modifier = Modifier
                                .weight(0.88f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (showSubLabels) {
                                DeckSectionMicroLabel("CUE")
                            }
                            DeckTallTextPad(
                                label = "CUE",
                                accent = TempoDecksColors.DangerAccent,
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

                        // Col D: Tall PLAY-PAUSE Pad (2-row BPM Studio Pro height)
                        Column(
                            modifier = Modifier
                                .weight(1.12f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (showSubLabels) {
                                DeckSectionMicroLabel("PLAY-PAUSE")
                            }
                            DeckPlayPausePad(
                                playing = state.playing,
                                enabled = state.loaded && !state.loading,
                                accent = accent,
                                onClick = { if (state.playing) onPause() else onPlay() },
                                modifier = Modifier
                                    .testTag("${deckTag}_play_pause")
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }
                    }

                    // 3. Bottom Strip: Position Seekbar + Auto-Next (->) / Repeat / SHUFFLE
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
                            accent = accent,
                            markerValue = if (state.loaded) state.cueSeconds else null,
                            enabled = state.loaded && state.durationSeconds > 0f,
                            onValueChange = onSeek,
                            modifier = Modifier
                                .testTag("${deckTag}_seekbar")
                                .weight(1f)
                                .height(if (denseVertical) 20.dp else metrics.sliderHeightDp.dp)
                        )
                        DeckModeIconToggle(
                            icon = TempoDecksIcons.ArrowRight,
                            contentDescription = "Auto-Next",
                            accent = accent,
                            active = state.modes.autoNext,
                            height = modeBtnH,
                            onClick = onToggleAutoNext,
                            modifier = Modifier.testTag("${deckTag}_mode_autonext")
                        )
                        DeckModeIconToggle(
                            icon = TempoDecksIcons.Repeat,
                            contentDescription = "Repeat",
                            accent = accent,
                            active = state.modes.repeat,
                            height = modeBtnH,
                            onClick = onToggleRepeat,
                            modifier = Modifier.testTag("${deckTag}_mode_repeat")
                        )
                        TempoActionButton(
                            label = if (compact) "SHF" else "SHUFFLE",
                            accent = accent,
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
 * Authentic BPM Studio Pro right-side PITCH section.
 * All controls are strictly disabled (`enabled = false`) because JUCE does not yet implement
 * Deck Pitch, Pitch Bend, A/B/C ranges, or Master Tempo DSP.
 */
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
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(TempoDecksColors.PanelElevated.copy(alpha = 0.65f))
            .border(1.dp, TempoDecksColors.ControlDisabledBorder, RoundedCornerShape(TempoDecksRadii.Sm))
            .padding(horizontal = 3.dp, vertical = if (dense) 2.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (expanded) {
            // Two sub-columns matching BPM Studio Pro desktop screenshot exactly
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
                        color = TempoDecksColors.TextDisabled,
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
                        accent = TempoDecksColors.TextDisabled,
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
            // Compact vertical column preserving exact BPM Studio Pro pitch controls without cramping Deck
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
                    accent = TempoDecksColors.TextDisabled,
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
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(TempoDecksColors.ControlDisabledBg)
            .border(1.dp, TempoDecksColors.ControlDisabledBorder, RoundedCornerShape(TempoDecksRadii.Xs)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = TempoDecksColors.TextDisabled,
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
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(TempoDecksColors.ControlDisabledBg)
            .border(1.dp, TempoDecksColors.ControlDisabledBorder, RoundedCornerShape(TempoDecksRadii.Xs)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TempoDecksColors.TextDisabled,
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
        color = if (disabled) TempoDecksColors.TextDisabled else TempoDecksColors.TextHint,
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
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(if (enabled) TempoDecksColors.ControlIdleBg else TempoDecksColors.ControlDisabledBg)
            .border(
                width = 1.dp,
                color = if (enabled) TempoDecksColors.PanelBorder else TempoDecksColors.ControlDisabledBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Sm)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) accent else TempoDecksColors.TextDisabled,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun DeckRoundIndicatorButton(
    label: String,
    accent: Color,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(
                when {
                    !enabled -> TempoDecksColors.ControlDisabledBg
                    active -> accent.copy(alpha = 0.24f)
                    else -> TempoDecksColors.ControlIdleBg
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    !enabled -> TempoDecksColors.ControlDisabledBorder
                    active -> accent
                    else -> TempoDecksColors.PanelBorder
                },
                shape = RoundedCornerShape(TempoDecksRadii.Sm)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            !enabled -> TempoDecksColors.TextDisabled.copy(alpha = 0.5f)
                            active -> accent
                            else -> accent.copy(alpha = 0.45f)
                        }
                    )
            )
            Text(
                text = label,
                color = if (enabled) (if (active) accent else TempoDecksColors.TextSecondary) else TempoDecksColors.TextDisabled,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DeckTallTextPad(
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
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(
                when {
                    !enabled -> TempoDecksColors.ControlDisabledBg
                    active -> accent.copy(alpha = 0.28f)
                    else -> accent.copy(alpha = 0.14f)
                }
            )
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = when {
                    !enabled -> TempoDecksColors.ControlDisabledBorder
                    active -> accent
                    else -> accent.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(TempoDecksRadii.Sm)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) accent else TempoDecksColors.TextDisabled,
            fontSize = if (compact) metrics.labelFontSp.sp else metrics.bodyFontSp.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.4.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun DeckPlayPausePad(
    playing: Boolean,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveAccent = if (playing) TempoDecksColors.SuccessAccent else accent
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(
                when {
                    !enabled -> TempoDecksColors.ControlDisabledBg
                    playing -> TempoDecksColors.SuccessAccent.copy(alpha = 0.28f)
                    else -> TempoDecksColors.SuccessAccent.copy(alpha = 0.15f)
                }
            )
            .border(
                width = if (playing) 1.6.dp else 1.dp,
                color = when {
                    !enabled -> TempoDecksColors.ControlDisabledBorder
                    playing -> TempoDecksColors.SuccessAccent
                    else -> TempoDecksColors.SuccessAccent.copy(alpha = 0.62f)
                },
                shape = RoundedCornerShape(TempoDecksRadii.Sm)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TempoDecksIcons.PlayPause,
            contentDescription = if (playing) "Pause" else "Play",
            tint = if (enabled) effectiveAccent else TempoDecksColors.TextDisabled,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun DeckModeIconToggle(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    active: Boolean,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(height)
            .width(height + 2.dp)
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(if (active) accent.copy(alpha = 0.26f) else TempoDecksColors.ControlIdleBg)
            .border(
                width = if (active) 1.4.dp else 1.dp,
                color = if (active) accent else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Xs)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) accent else TempoDecksColors.TextMuted,
            modifier = Modifier.size(12.dp)
        )
    }
}

/**
 * Leaf composable reading 65 ms [positionProvider] so only this text recomposes during playback.
 * Tap toggles between ELAPSED (`01:42 / 04:00`) and REMAIN (`-02:18 / 04:00`).
 */
@Composable
private fun DeckTimeReadout(
    positionProvider: () -> Float,
    durationSeconds: Float,
    showRemaining: Boolean,
    accent: Color,
    dense: Boolean,
    onToggleMode: () -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val pos = positionProvider()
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
            color = TempoDecksColors.TextHint,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = "$primary/${DjConsoleMath.formatDeckTime(durationSeconds)}",
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontSize = if (dense) 11.sp else metrics.readoutFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
