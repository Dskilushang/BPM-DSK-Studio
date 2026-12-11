package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.components.TempoIconButton
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import kotlin.math.roundToInt

/**
 * Tempo Decks 9-Pad Sample Player Workspace Module.
 *
 * Preserves all 9 independent JUCE DSP pads, simultaneous multi-trigger playback,
 * ONE_SHOT / HOLD / LOOP trigger modes, individual volume and SAF persistence,
 * while giving every pad a clean full-surface touch target free of micro-button collisions.
 */
@Composable
internal fun SamplePlayerWorkspaceContent(
    pads: List<SamplePadConfig>,
    compact: Boolean,
    onLoadPad: (Int) -> Unit,
    onTriggerPad: (Int) -> Unit,
    onReleasePad: (Int) -> Unit,
    onStopPad: (Int) -> Unit,
    onVolumeChange: (Int, Float) -> Unit,
    onModeChange: (Int, SampleTriggerMode) -> Unit,
    onClearPad: (Int) -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val normalized = remember(pads) { SamplePadJsonCodec.normalize(pads) }
    var selectedPadIndex by remember { mutableIntStateOf(0) }
    val selected = normalized[selectedPadIndex.coerceIn(0, SamplePadEngineMath.PAD_COUNT - 1)]
    val barBtnH = if (compact) 22.dp else 26.dp

    val selectedModeAccent = when (selected.triggerMode) {
        SampleTriggerMode.ONE_SHOT -> TempoDecksColors.DeckAAccent
        SampleTriggerMode.HOLD -> TempoDecksColors.DeckBAccent
        SampleTriggerMode.LOOP -> TempoDecksColors.SuccessAccent
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(if (compact) TempoDecksSpacing.Xs else TempoDecksSpacing.Sm)
    ) {
        // Dedicated Selected-Pad Control Strip (eliminates accidental micro-taps inside the 3x3 pads)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(TempoDecksRadii.Sm))
                .background(TempoDecksColors.PanelElevated)
                .border(1.dp, TempoDecksColors.PanelBorder, RoundedCornerShape(TempoDecksRadii.Sm))
                .padding(horizontal = TempoDecksSpacing.Sm, vertical = if (compact) 3.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                    .background(if (selected.playing) TempoDecksColors.SuccessAccent.copy(alpha = 0.22f) else TempoDecksColors.LcdBg)
                    .border(
                        1.dp,
                        if (selected.playing) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckAAccent.copy(alpha = 0.6f),
                        RoundedCornerShape(TempoDecksRadii.Xs)
                    )
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "P${selected.padIndex + 1}",
                    color = if (selected.playing) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckAAccent,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
            }

            TempoActionButton(
                label = selected.triggerMode.shortLabel,
                accent = selectedModeAccent,
                style = TempoButtonStyle.PILL,
                active = true,
                height = barBtnH,
                horizontalPadding = 6.dp,
                onClick = { onModeChange(selected.padIndex, selected.triggerMode.next()) }
            )

            TempoHorizontalSlider(
                valueProvider = { selected.volume },
                valueRange = 0f..1f,
                accent = if (selected.playing) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckBAccent,
                resetValue = SamplePadEngineMath.DEFAULT_PAD_VOLUME,
                onValueChange = { onVolumeChange(selected.padIndex, it) },
                modifier = Modifier
                    .weight(1f)
                    .height(if (compact) 20.dp else 24.dp)
            )

            Text(
                text = "${(selected.volume * 100f).roundToInt()}%",
                color = TempoDecksColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )

            TempoIconButton(
                icon = TempoDecksIcons.FolderOpen,
                contentDescription = "Charger un échantillon dans Pad ${selected.padIndex + 1}",
                accent = TempoDecksColors.DeckAAccent,
                size = barBtnH,
                onClick = { onLoadPad(selected.padIndex) }
            )

            // Dedicated PLAY / HOLD tactile trigger for selected pad
            val canPlay = selected.hasAssignedSample && selected.available
            Row(
                modifier = Modifier
                    .height(barBtnH)
                    .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                    .background(if (canPlay) TempoDecksColors.SuccessAccent.copy(alpha = 0.22f) else TempoDecksColors.ControlDisabledBg)
                    .border(
                        1.dp,
                        if (canPlay) TempoDecksColors.SuccessAccent else TempoDecksColors.ControlDisabledBorder,
                        RoundedCornerShape(TempoDecksRadii.Xs)
                    )
                    .pointerInput(selected.padIndex, selected.triggerMode, canPlay) {
                        detectTapGestures(
                            onPress = {
                                if (canPlay) {
                                    onTriggerPad(selected.padIndex)
                                    tryAwaitRelease()
                                    if (selected.triggerMode == SampleTriggerMode.HOLD) {
                                        onReleasePad(selected.padIndex)
                                    }
                                }
                            }
                        )
                    }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = TempoDecksIcons.Play,
                    contentDescription = null,
                    tint = if (canPlay) TempoDecksColors.SuccessAccent else TempoDecksColors.TextDisabled,
                    modifier = Modifier.size(11.dp)
                )
                if (!compact) {
                    Text(
                        text = if (selected.triggerMode == SampleTriggerMode.HOLD) "HOLD" else "PLAY",
                        color = if (canPlay) TempoDecksColors.SuccessAccent else TempoDecksColors.TextDisabled,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }

            TempoIconButton(
                icon = TempoDecksIcons.Stop,
                contentDescription = "Arrêter Pad ${selected.padIndex + 1}",
                accent = TempoDecksColors.DangerAccent,
                active = selected.playing,
                enabled = selected.playing,
                size = barBtnH,
                onClick = { onStopPad(selected.padIndex) }
            )

            if (selected.hasAssignedSample) {
                TempoIconButton(
                    icon = TempoDecksIcons.Trash,
                    contentDescription = "Vider Pad ${selected.padIndex + 1}",
                    accent = TempoDecksColors.TextMuted,
                    size = barBtnH,
                    onClick = { onClearPad(selected.padIndex) }
                )
            }
        }

        // 3 x 3 Independent Pad Grid (Pad 1 to Pad 9)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) TempoDecksSpacing.Xs else TempoDecksSpacing.Sm)
        ) {
            for (row in 0 until 3) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) TempoDecksSpacing.Xs else TempoDecksSpacing.Sm)
                ) {
                    for (col in 0 until 3) {
                        val pad = normalized[row * 3 + col]
                        SamplePadTile(
                            pad = pad,
                            selected = pad.padIndex == selectedPadIndex,
                            compact = compact,
                            onSelect = { selectedPadIndex = pad.padIndex },
                            onLoad = {
                                selectedPadIndex = pad.padIndex
                                onLoadPad(pad.padIndex)
                            },
                            onTrigger = {
                                selectedPadIndex = pad.padIndex
                                onTriggerPad(pad.padIndex)
                            },
                            onRelease = { onReleasePad(pad.padIndex) },
                            onStop = {
                                selectedPadIndex = pad.padIndex
                                onStopPad(pad.padIndex)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SamplePadTile(
    pad: SamplePadConfig,
    selected: Boolean,
    compact: Boolean,
    onSelect: () -> Unit,
    onLoad: () -> Unit,
    onTrigger: () -> Unit,
    onRelease: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val latestPad by rememberUpdatedState(pad)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnLoad by rememberUpdatedState(onLoad)
    val latestOnTrigger by rememberUpdatedState(onTrigger)
    val latestOnRelease by rememberUpdatedState(onRelease)

    val visual = pad.visualState()
    val bgColor = when (visual) {
        SamplePadVisualState.PLAYING -> TempoDecksColors.PadPlayingBg
        SamplePadVisualState.READY -> TempoDecksColors.PadReadyBg
        SamplePadVisualState.UNAVAILABLE -> TempoDecksColors.PadUnavailableBg
        SamplePadVisualState.LOADING -> TempoDecksColors.PadLoadingBg
        SamplePadVisualState.EMPTY -> TempoDecksColors.PadEmptyBg
    }
    val borderColor = when {
        visual == SamplePadVisualState.PLAYING -> TempoDecksColors.SuccessAccent
        visual == SamplePadVisualState.UNAVAILABLE -> TempoDecksColors.DangerAccent
        selected -> TempoDecksColors.DeckAAccent
        visual == SamplePadVisualState.READY -> TempoDecksColors.DeckBAccent.copy(alpha = 0.65f)
        visual == SamplePadVisualState.LOADING -> TempoDecksColors.DeckAAccent.copy(alpha = 0.72f)
        else -> TempoDecksColors.PanelBorder
    }
    val ledColor = when (visual) {
        SamplePadVisualState.PLAYING -> TempoDecksColors.SuccessAccent
        SamplePadVisualState.UNAVAILABLE -> TempoDecksColors.DangerAccent
        SamplePadVisualState.READY -> TempoDecksColors.DeckBAccent
        SamplePadVisualState.LOADING -> TempoDecksColors.DeckAAccent
        SamplePadVisualState.EMPTY -> TempoDecksColors.TextDisabled
    }
    val titleColor = when (visual) {
        SamplePadVisualState.PLAYING -> TempoDecksColors.SuccessAccent
        SamplePadVisualState.UNAVAILABLE -> TempoDecksColors.TextUnavailable
        SamplePadVisualState.READY -> TempoDecksColors.TextPrimary
        SamplePadVisualState.LOADING -> TempoDecksColors.DeckAAccent
        SamplePadVisualState.EMPTY -> TempoDecksColors.TextHint
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(bgColor)
            .border(
                width = if (selected || visual == SamplePadVisualState.PLAYING) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(TempoDecksRadii.Sm)
            )
            .pointerInput(pad.padIndex) {
                detectTapGestures(
                    onPress = {
                        val current = latestPad
                        latestOnSelect()
                        if (!current.hasAssignedSample || !current.available) {
                            val released = tryAwaitRelease()
                            if (released) latestOnLoad()
                        } else if (!current.loading) {
                            latestOnTrigger()
                            tryAwaitRelease()
                            if (current.triggerMode == SampleTriggerMode.HOLD) {
                                latestOnRelease()
                            }
                        }
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = if (compact) 2.dp else 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Row: LED + Pad Index + Mode Tag + optional Stop chip when playing
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(ledColor)
                    )
                    Text(
                        text = "P${pad.padIndex + 1}",
                        color = ledColor,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }

                if (pad.playing) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                            .background(TempoDecksColors.DangerAccent.copy(alpha = 0.28f))
                            .border(1.dp, TempoDecksColors.DangerAccent, RoundedCornerShape(TempoDecksRadii.Xs))
                            .clickable(onClick = onStop)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = TempoDecksIcons.Stop,
                            contentDescription = "Arrêter Pad ${pad.padIndex + 1}",
                            tint = TempoDecksColors.DangerAccent,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                } else if (pad.hasAssignedSample) {
                    Text(
                        text = pad.triggerMode.shortLabel,
                        color = TempoDecksColors.TextSubtle,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            // Sample Title / Status
            Text(
                text = when (visual) {
                    SamplePadVisualState.LOADING -> "Chargement…"
                    SamplePadVisualState.UNAVAILABLE -> "INDISP. · ${pad.displayName()}"
                    SamplePadVisualState.EMPTY -> "+ Charger"
                    else -> pad.displayName()
                },
                color = titleColor,
                fontSize = metrics.microFontSp.sp,
                fontWeight = if (visual == SamplePadVisualState.READY || visual == SamplePadVisualState.PLAYING) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Normal
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Slim bottom volume gauge bar (visual-only, zero extra text crowding)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(TempoDecksColors.TrackRailBg)
        ) {
            if (pad.hasAssignedSample && pad.available) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(pad.volume.coerceIn(0f, 1f))
                        .background(if (pad.playing) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckBAccent.copy(alpha = 0.72f))
                )
            }
        }
    }
}
