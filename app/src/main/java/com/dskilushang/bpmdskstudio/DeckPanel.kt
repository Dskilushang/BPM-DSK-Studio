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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.components.TempoStatusBadge
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing

/**
 * Tempo Decks Pro Deck Panel (Deck A / Deck B).
 *
 * Displays already-extracted track metadata (title, artist, BPM, format),
 * tap-to-toggle Elapsed / Remaining (-MM:SS) monospace readout via [positionProvider],
 * tactile seekbar with CUE marker, and unified icon-backed transport pads.
 */
@Composable
internal fun DeckPanel(
    title: String,
    state: DeckUiState,
    positionProvider: () -> Float,
    accent: Color,
    onSeek: (Float) -> Unit,
    onLoad: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onCue: () -> Unit,
    onCup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val compact = metrics.isCompact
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
    val bpmText = state.metadata.bpm?.let { state.metadata.displayBpm() }.orEmpty()
    val formatText = state.metadata.displayFormat()

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(TempoDecksRadii.Lg))
            .background(TempoDecksColors.PanelSurface)
            .border(
                width = if (state.playing) 1.5.dp else 1.dp,
                color = if (state.playing) accent.copy(alpha = 0.78f) else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Lg)
            )
    ) {
        // Signature Tempo Decks top channel accent bar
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
                    horizontal = metrics.panelPaddingHorizontalDp.dp,
                    vertical = (metrics.panelPaddingVerticalDp - 1f).coerceAtLeast(3f).dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else TempoDecksSpacing.Sm)
        ) {
            // Deck Header: Identity + Metadata Pills (BPM / Format) + Live LED Status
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
                        fontSize = metrics.titleFontSp.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                        maxLines = 1
                    )
                    if (bpmText.isNotEmpty()) {
                        DeckMetadataTag(label = bpmText, accent = accent)
                    }
                    if (formatText.isNotEmpty() && (!compact || bpmText.isEmpty())) {
                        DeckMetadataTag(label = formatText, accent = TempoDecksColors.TextSubtle)
                    }
                }
                TempoStatusBadge(
                    label = statusLabel,
                    accent = statusAccent,
                    active = state.playing || state.loading || state.loaded,
                    showLed = true
                )
            }

            // Recessed Pro LCD Screen (Track Title, Artist, Elapsed/Remaining Toggle, CUE Readout)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(TempoDecksRadii.Sm))
                    .background(TempoDecksColors.LcdBg)
                    .border(
                        width = 1.dp,
                        color = if (state.playing) accent.copy(alpha = 0.35f) else TempoDecksColors.LcdBorder,
                        shape = RoundedCornerShape(TempoDecksRadii.Sm)
                    )
                    .padding(horizontal = TempoDecksSpacing.Sm, vertical = if (compact) 3.dp else TempoDecksSpacing.Sm),
                verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp)
            ) {
                if (compact) {
                    val titleLine = if (artistText.isNotEmpty()) {
                        "${state.metadata.title} · $artistText"
                    } else {
                        state.metadata.title
                    }
                    Text(
                        text = titleLine,
                        color = if (state.loaded) TempoDecksColors.TextPrimary else TempoDecksColors.TextHint,
                        fontSize = metrics.bodyFontSp.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = state.metadata.title,
                        color = if (state.loaded) TempoDecksColors.TextPrimary else TempoDecksColors.TextHint,
                        fontSize = metrics.bodyFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        if (artistText.isNotEmpty()) append(artistText)
                        val album = state.metadata.album?.takeIf { it.isNotBlank() }
                        if (album != null) {
                            if (isNotEmpty()) append(" · ")
                            append(album)
                        }
                        if (formatText.isNotEmpty() && bpmText.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append(formatText)
                        }
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            color = TempoDecksColors.TextSubtle,
                            fontSize = metrics.microFontSp.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DeckTimeReadout(
                        positionProvider = positionProvider,
                        durationSeconds = state.durationSeconds,
                        showRemaining = showRemainingTime,
                        accent = accent,
                        onToggleMode = { showRemainingTime = !showRemainingTime }
                    )
                    Text(
                        text = "CUE ${DjConsoleMath.formatDeckTime(state.cueSeconds)}",
                        color = if (state.cueSeconds > 0f) TempoDecksColors.DangerAccent else TempoDecksColors.TextHint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = if (state.cueSeconds > 0f) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }

            // Tactile Seekbar with CUE Marker (Draw-phase telemetry read only)
            TempoHorizontalSlider(
                valueProvider = { positionProvider().coerceIn(0f, state.durationSeconds.coerceAtLeast(0.01f)) },
                valueRange = 0f..state.durationSeconds.coerceAtLeast(0.01f),
                accent = accent,
                markerValue = if (state.loaded) state.cueSeconds else null,
                enabled = state.loaded && state.durationSeconds > 0f,
                onValueChange = onSeek,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.sliderHeightDp.dp)
            )

            Spacer(Modifier.weight(1f))

            // Secondary Deck Actions: LOAD / CUE / CUP
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
            ) {
                TempoActionButton(
                    label = "LOAD",
                    accent = accent,
                    style = TempoButtonStyle.SECONDARY,
                    icon = TempoDecksIcons.FolderOpen,
                    enabled = !state.loading,
                    horizontalPadding = if (compact) 4.dp else TempoDecksSpacing.Sm,
                    onClick = onLoad,
                    modifier = Modifier.weight(1f)
                )
                TempoActionButton(
                    label = "CUE",
                    accent = TempoDecksColors.DangerAccent,
                    style = TempoButtonStyle.SECONDARY,
                    active = state.cueSeconds > 0f,
                    enabled = state.loaded && !state.loading,
                    horizontalPadding = if (compact) 4.dp else TempoDecksSpacing.Sm,
                    onClick = onCue,
                    modifier = Modifier.weight(1f)
                )
                TempoActionButton(
                    label = "CUP",
                    accent = accent,
                    style = TempoButtonStyle.SECONDARY,
                    enabled = state.loaded && !state.loading,
                    horizontalPadding = if (compact) 4.dp else TempoDecksSpacing.Sm,
                    onClick = onCup,
                    modifier = Modifier.weight(1f)
                )
            }

            // Primary Transport Row: PLAY / PAUSE / STOP
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
            ) {
                TempoActionButton(
                    label = if (compact) "" else "PLAY",
                    accent = TempoDecksColors.SuccessAccent,
                    style = TempoButtonStyle.PRIMARY,
                    icon = TempoDecksIcons.Play,
                    iconSize = if (compact) 15.dp else 14.dp,
                    active = state.playing,
                    enabled = state.loaded && !state.playing && !state.loading,
                    horizontalPadding = if (compact) 4.dp else TempoDecksSpacing.Sm,
                    onClick = onPlay,
                    modifier = Modifier.weight(1.15f)
                )
                TempoActionButton(
                    label = if (compact) "" else "PAUSE",
                    accent = accent,
                    style = TempoButtonStyle.PRIMARY,
                    icon = TempoDecksIcons.Pause,
                    iconSize = if (compact) 15.dp else 14.dp,
                    enabled = state.playing,
                    horizontalPadding = if (compact) 4.dp else TempoDecksSpacing.Sm,
                    onClick = onPause,
                    modifier = Modifier.weight(1f)
                )
                TempoActionButton(
                    label = if (compact) "" else "STOP",
                    accent = TempoDecksColors.TextMuted,
                    style = TempoButtonStyle.PRIMARY,
                    icon = TempoDecksIcons.Stop,
                    iconSize = if (compact) 14.dp else 13.dp,
                    enabled = state.loaded && !state.loading,
                    horizontalPadding = if (compact) 4.dp else TempoDecksSpacing.Sm,
                    onClick = onStop,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DeckMetadataTag(
    label: String,
    accent: Color
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(TempoDecksColors.PanelElevated)
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(TempoDecksRadii.Xs))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Leaf composable reading 65 ms [positionProvider] so only this text recomposes during playback.
 * Tap toggles between Elapsed (`01:42 / 04:00`) and Remaining (`-02:18 / 04:00`).
 */
@Composable
private fun DeckTimeReadout(
    positionProvider: () -> Float,
    durationSeconds: Float,
    showRemaining: Boolean,
    accent: Color,
    onToggleMode: () -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val pos = positionProvider()
    val primary = if (showRemaining) {
        DeckTrackMetadata.formatRemainingTime(pos, durationSeconds)
    } else {
        DjConsoleMath.formatDeckTime(pos)
    }
    Text(
        text = "$primary / ${DjConsoleMath.formatDeckTime(durationSeconds)}",
        color = accent,
        fontFamily = FontFamily.Monospace,
        fontSize = metrics.readoutFontSp.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier.clickable(onClick = onToggleMode)
    )
}
