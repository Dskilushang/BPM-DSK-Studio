package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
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
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.bpmBeveledKeycap
import com.dskilushang.bpmdskstudio.ui.theme.bpmBrushedFaceplate
import kotlin.math.roundToInt

/**
 * Pure-Kotlin layout contract for the authentic BPM Studio Pro 3x3 numeric Sample Player pad grid:
 * Top row:    7, 8, 9  (pad indices 6, 7, 8)
 * Middle row: 4, 5, 6  (pad indices 3, 4, 5)
 * Bottom row: 1, 2, 3  (pad indices 0, 1, 2)
 */
internal object BpmSamplePlayerLayout {
    val PAD_GRID_INDICES: List<List<Int>> = listOf(
        listOf(6, 7, 8),
        listOf(3, 4, 5),
        listOf(0, 1, 2)
    )

    fun displayNumbersMatrix(): List<List<Int>> =
        PAD_GRID_INDICES.map { row -> row.map { it + 1 } }

    fun previousPadIndex(current: Int): Int =
        (current - 1 + SamplePadEngineMath.PAD_COUNT) % SamplePadEngineMath.PAD_COUNT
}

/**
 * Module 2 — Authentic ALCATECH BPM Studio Pro Central 9-Pad SAMPLE PLAYER.
 *
 * - Brushed Silver/Titanium faceplate with top status LED
 * - 3x3 3D beveled numeric pad grid in exact order 7-8-9 / 4-5-6 / 1-2-3
 * - Transport strip directly below pads (<, Eject/Load, Play/Hold, Stop, Clear)
 * - Calibrated horizontal VOLUME fader (real per-pad JUCE DSP volume & SAF persistence)
 * - Calibrated horizontal PITCH fader (strictly disabled until native sample pitch DSP exists)
 */
@Composable
internal fun CentralSamplePlayerPanel(
    pads: List<SamplePadConfig>,
    compact: Boolean,
    dense: Boolean,
    onLoadPad: (Int) -> Unit,
    onTriggerPad: (Int) -> Unit,
    onReleasePad: (Int) -> Unit,
    onStopPad: (Int) -> Unit,
    onStopAllPads: () -> Unit,
    onVolumeChange: (Int, Float) -> Unit,
    onModeChange: (Int, SampleTriggerMode) -> Unit,
    onClearPad: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val normalized = remember(pads) { SamplePadJsonCodec.normalize(pads) }
    var selectedPadIndex by remember { mutableIntStateOf(0) }
    val selected = normalized[selectedPadIndex.coerceIn(0, SamplePadEngineMath.PAD_COUNT - 1)]
    val playingCount = normalized.count { it.playing }
    val loadedCount = normalized.count { it.hasAssignedSample && it.available }
    val selectedModeAccent = when (selected.triggerMode) {
        SampleTriggerMode.ONE_SHOT -> BpmHardwareColors.LcdAmber
        SampleTriggerMode.HOLD -> BpmHardwareColors.LcdCurveCyan
        SampleTriggerMode.LOOP -> BpmHardwareColors.LedGreen
    }
    val canPlaySelected = selected.hasAssignedSample && selected.available
    val transportH = if (dense) 17.dp else if (compact) 21.dp else 24.dp
    val sliderH = if (dense) 13.dp else if (compact) 16.dp else 18.dp

    Column(
        modifier = modifier
            .testTag("central_sample_player")
            .fillMaxWidth()
            .bpmBrushedFaceplate(
                cornerRadius = 5.dp,
                activeAccent = if (playingCount > 0) BpmHardwareColors.LedGreen.copy(alpha = 0.78f) else null
            )
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (dense) 2.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp)
    ) {
        if (!dense) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Authentic BPM Studio Pro top status LED
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                playingCount > 0 -> BpmHardwareColors.LedGreen
                                loadedCount > 0 -> BpmHardwareColors.LedAmber
                                else -> BpmHardwareColors.LedOff
                            }
                        )
                        .border(0.6.dp, BpmHardwareColors.RimDark, CircleShape)
                )
                Text(
                    text = "SAMPLE PLAYER",
                    color = BpmHardwareColors.SilkscreenText,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    maxLines = 1
                )
                Text(
                    text = "P${selected.padIndex + 1}·${selected.displayName()}",
                    color = if (selected.playing) BpmHardwareColors.LedGreen else BpmHardwareColors.SilkscreenSubtle,
                    fontSize = metrics.microFontSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TempoActionButton(
                    label = selected.triggerMode.shortLabel,
                    accent = selectedModeAccent,
                    style = TempoButtonStyle.PILL,
                    active = true,
                    height = 20.dp,
                    horizontalPadding = 4.dp,
                    onClick = { onModeChange(selected.padIndex, selected.triggerMode.next()) },
                    modifier = Modifier.testTag("sample_mode_cycle")
                )
                if (playingCount > 0) {
                    TempoActionButton(
                        label = "ALL■",
                        accent = BpmHardwareColors.LedRed,
                        style = TempoButtonStyle.PILL,
                        active = true,
                        height = 20.dp,
                        horizontalPadding = 4.dp,
                        onClick = onStopAllPads,
                        modifier = Modifier.testTag("sample_stop_all")
                    )
                }
            }
        }

        // Authentic BPM Studio Pro 3 x 3 3D Beveled Numeric Keypad: 7-8-9 / 4-5-6 / 1-2-3
        Column(
            modifier = Modifier
                .testTag("sample_pad_grid")
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp)
        ) {
            for (rowIndices in BpmSamplePlayerLayout.PAD_GRID_INDICES) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp)
                ) {
                    for (padIdx in rowIndices) {
                        val pad = normalized[padIdx]
                        CentralSamplePadKey(
                            pad = pad,
                            selected = pad.padIndex == selectedPadIndex,
                            dense = dense,
                            onSelectAndLoad = {
                                selectedPadIndex = pad.padIndex
                                onLoadPad(pad.padIndex)
                            },
                            onTrigger = {
                                selectedPadIndex = pad.padIndex
                                onTriggerPad(pad.padIndex)
                            },
                            onRelease = { onReleasePad(pad.padIndex) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        // Transport Strip Directly Below the 3x3 Keypad (<, Eject/Load, Play/Hold, Stop, Clear)
        Row(
            modifier = Modifier
                .testTag("sample_transport_row")
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SampleTransportKey(
                icon = TempoDecksIcons.ArrowLeft,
                contentDescription = "Pad précédent",
                accent = BpmHardwareColors.LcdAmber,
                enabled = true,
                height = transportH,
                onClick = { selectedPadIndex = BpmSamplePlayerLayout.previousPadIndex(selectedPadIndex) },
                modifier = Modifier
                    .testTag("sample_prev")
                    .weight(1f)
            )
            SampleTransportKey(
                icon = TempoDecksIcons.Eject,
                contentDescription = "Charger un échantillon dans Pad ${selected.padIndex + 1}",
                accent = BpmHardwareColors.LcdAmber,
                enabled = true,
                height = transportH,
                onClick = { onLoadPad(selected.padIndex) },
                modifier = Modifier
                    .testTag("sample_eject")
                    .weight(1f)
            )
            // Tactile 3D Play / Hold trigger for selected pad
            val latestSelected by rememberUpdatedState(selected)
            val latestTrigger by rememberUpdatedState(onTriggerPad)
            val latestRelease by rememberUpdatedState(onReleasePad)
            Box(
                modifier = Modifier
                    .testTag("sample_play")
                    .weight(1.1f)
                    .height(transportH)
                    .bpmBeveledKeycap(
                        topColor = if (canPlaySelected) {
                            if (selected.playing) BpmHardwareColors.PlayGreenTop else lerp(BpmHardwareColors.KeySilverTop, BpmHardwareColors.LedGreen, 0.30f)
                        } else {
                            BpmHardwareColors.KeyDisabledTop
                        },
                        midColor = if (canPlaySelected) {
                            if (selected.playing) BpmHardwareColors.PlayGreenMid else lerp(BpmHardwareColors.KeySilverMid, BpmHardwareColors.LedGreen, 0.22f)
                        } else {
                            BpmHardwareColors.KeyDisabledTop
                        },
                        bottomColor = if (canPlaySelected) {
                            if (selected.playing) BpmHardwareColors.PlayGreenBottom else BpmHardwareColors.KeySilverBottom
                        } else {
                            BpmHardwareColors.KeyDisabledBottom
                        },
                        borderColor = if (canPlaySelected) BpmHardwareColors.LedGreen else BpmHardwareColors.RimDark,
                        cornerRadius = 3.dp,
                        enabled = canPlaySelected
                    )
                    .pointerInput(selected.padIndex, canPlaySelected) {
                        detectTapGestures(
                            onPress = {
                                if (canPlaySelected) {
                                    val target = latestSelected
                                    latestTrigger(target.padIndex)
                                    tryAwaitRelease()
                                    if (target.triggerMode == SampleTriggerMode.HOLD) {
                                        latestRelease(target.padIndex)
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TempoDecksIcons.Play,
                    contentDescription = "Lire Pad ${selected.padIndex + 1}",
                    tint = if (canPlaySelected) Color.White else BpmHardwareColors.SilkscreenDisabled,
                    modifier = Modifier.size(12.dp)
                )
            }
            SampleTransportKey(
                icon = TempoDecksIcons.Stop,
                contentDescription = "Arrêter Pad ${selected.padIndex + 1}",
                accent = BpmHardwareColors.LedRed,
                enabled = selected.playing || playingCount > 0,
                height = transportH,
                onClick = {
                    if (selected.playing) onStopPad(selected.padIndex) else onStopAllPads()
                },
                modifier = Modifier
                    .testTag("sample_stop")
                    .weight(0.9f)
            )
            SampleTransportKey(
                icon = TempoDecksIcons.Close,
                contentDescription = "Vider Pad ${selected.padIndex + 1}",
                accent = BpmHardwareColors.SilkscreenText,
                enabled = selected.hasAssignedSample,
                height = transportH,
                onClick = { onClearPad(selected.padIndex) },
                modifier = Modifier
                    .testTag("sample_clear")
                    .weight(0.8f)
            )
            if (dense) {
                TempoActionButton(
                    label = selected.triggerMode.shortLabel,
                    accent = selectedModeAccent,
                    style = TempoButtonStyle.PILL,
                    active = true,
                    height = transportH,
                    horizontalPadding = 4.dp,
                    onClick = { onModeChange(selected.padIndex, selected.triggerMode.next()) },
                    modifier = Modifier.testTag("sample_mode_cycle")
                )
            }
        }

        if (dense) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .testTag("sample_volume_row")
                        .weight(1.25f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "VOL",
                        color = BpmHardwareColors.SilkscreenSubtle,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    TempoHorizontalSlider(
                        valueProvider = { selected.volume },
                        valueRange = 0f..1f,
                        accent = if (selected.playing) BpmHardwareColors.LedGreen else BpmHardwareColors.LcdCurveBlue,
                        resetValue = SamplePadEngineMath.DEFAULT_PAD_VOLUME,
                        showTicks = true,
                        onValueChange = { onVolumeChange(selected.padIndex, it) },
                        modifier = Modifier
                            .weight(1f)
                            .height(sliderH)
                    )
                }
                Row(
                    modifier = Modifier
                        .testTag("sample_pitch_row")
                        .weight(0.75f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "PTC",
                        color = BpmHardwareColors.SilkscreenDisabled,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    TempoHorizontalSlider(
                        valueProvider = { 0f },
                        valueRange = -1f..1f,
                        accent = BpmHardwareColors.SilkscreenDisabled,
                        centerMark = 0f,
                        enabled = false,
                        showTicks = true,
                        onValueChange = {},
                        modifier = Modifier
                            .weight(1f)
                            .height(sliderH)
                    )
                }
            }
        } else {
            // Calibrated Horizontal VOLUME Slider (-Inf · dB · +0)
            Row(
                modifier = Modifier
                    .testTag("sample_volume_row")
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "VOL",
                    color = BpmHardwareColors.SilkscreenSubtle,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(24.dp),
                    maxLines = 1
                )
                TempoHorizontalSlider(
                    valueProvider = { selected.volume },
                    valueRange = 0f..1f,
                    accent = if (selected.playing) BpmHardwareColors.LedGreen else BpmHardwareColors.LcdCurveBlue,
                    resetValue = SamplePadEngineMath.DEFAULT_PAD_VOLUME,
                    showTicks = true,
                    onValueChange = { onVolumeChange(selected.padIndex, it) },
                    modifier = Modifier
                        .weight(1f)
                        .height(sliderH)
                )
                Text(
                    text = "${(selected.volume * 100f).roundToInt()}%",
                    color = BpmHardwareColors.LcdDigits,
                    fontFamily = FontFamily.Monospace,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(28.dp),
                    maxLines = 1
                )
            }

            // Calibrated Horizontal PITCH Slider (strictly disabled until JUCE sample pitch DSP exists)
            Row(
                modifier = Modifier
                    .testTag("sample_pitch_row")
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "PTC",
                    color = BpmHardwareColors.SilkscreenDisabled,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(24.dp),
                    maxLines = 1
                )
                TempoHorizontalSlider(
                    valueProvider = { 0f },
                    valueRange = -1f..1f,
                    accent = BpmHardwareColors.SilkscreenDisabled,
                    centerMark = 0f,
                    enabled = false,
                    showTicks = true,
                    onValueChange = {},
                    modifier = Modifier
                        .weight(1f)
                        .height(sliderH)
                )
                Text(
                    text = "0%",
                    color = BpmHardwareColors.SilkscreenDisabled,
                    fontFamily = FontFamily.Monospace,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(28.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CentralSamplePadKey(
    pad: SamplePadConfig,
    selected: Boolean,
    dense: Boolean,
    onSelectAndLoad: () -> Unit,
    onTrigger: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val visual = pad.visualState()
    val latestPad by rememberUpdatedState(pad)
    val latestSelectAndLoad by rememberUpdatedState(onSelectAndLoad)
    val latestTrigger by rememberUpdatedState(onTrigger)
    val latestRelease by rememberUpdatedState(onRelease)

    val modeAccent = when (pad.triggerMode) {
        SampleTriggerMode.ONE_SHOT -> BpmHardwareColors.LcdAmber
        SampleTriggerMode.HOLD -> BpmHardwareColors.LcdCurveCyan
        SampleTriggerMode.LOOP -> BpmHardwareColors.LedGreen
    }

    val topC = when (visual) {
        SamplePadVisualState.PLAYING -> BpmHardwareColors.PlayGreenTop
        SamplePadVisualState.READY -> lerp(BpmHardwareColors.KeySilverTop, modeAccent, if (selected) 0.34f else 0.22f)
        SamplePadVisualState.LOADING -> lerp(BpmHardwareColors.KeySilverTop, BpmHardwareColors.LedAmber, 0.30f)
        SamplePadVisualState.UNAVAILABLE -> lerp(BpmHardwareColors.KeySilverTop, BpmHardwareColors.LedRed, 0.30f)
        SamplePadVisualState.EMPTY -> if (selected) BpmHardwareColors.KeySilverTop else BpmHardwareColors.TitaniumTop
    }
    val midC = when (visual) {
        SamplePadVisualState.PLAYING -> BpmHardwareColors.PlayGreenMid
        SamplePadVisualState.READY -> lerp(BpmHardwareColors.KeySilverMid, modeAccent, if (selected) 0.24f else 0.14f)
        else -> BpmHardwareColors.KeySilverMid
    }
    val botC = when (visual) {
        SamplePadVisualState.PLAYING -> BpmHardwareColors.PlayGreenBottom
        else -> BpmHardwareColors.KeySilverBottom
    }

    val borderColor = when {
        visual == SamplePadVisualState.PLAYING -> BpmHardwareColors.PlayGreenBevel
        visual == SamplePadVisualState.UNAVAILABLE -> BpmHardwareColors.LedRed
        selected -> Color.White
        visual == SamplePadVisualState.READY -> modeAccent.copy(alpha = 0.72f)
        else -> BpmHardwareColors.RimDark
    }

    val numberColor = when (visual) {
        SamplePadVisualState.PLAYING -> Color.White
        SamplePadVisualState.READY -> modeAccent
        SamplePadVisualState.LOADING -> BpmHardwareColors.LedAmber
        SamplePadVisualState.UNAVAILABLE -> BpmHardwareColors.LedRed
        SamplePadVisualState.EMPTY -> if (selected) Color.White else BpmHardwareColors.SilkscreenText
    }

    Box(
        modifier = modifier
            .testTag("sample_pad_${pad.padIndex + 1}")
            .bpmBeveledKeycap(
                topColor = topC,
                midColor = midC,
                bottomColor = botC,
                bevelHighlight = if (visual == SamplePadVisualState.PLAYING) BpmHardwareColors.PlayGreenBevel else BpmHardwareColors.BevelHighlight,
                borderColor = borderColor,
                cornerRadius = 3.dp,
                pressed = visual == SamplePadVisualState.PLAYING,
                enabled = true
            )
            .pointerInput(pad.padIndex) {
                detectTapGestures(
                    onPress = {
                        val current = latestPad
                        if (!current.hasAssignedSample || !current.available) {
                            tryAwaitRelease()
                            latestSelectAndLoad()
                            return@detectTapGestures
                        }
                        latestTrigger()
                        tryAwaitRelease()
                        if (current.triggerMode == SampleTriggerMode.HOLD) {
                            latestRelease()
                        }
                    }
                )
            }
            .padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        if (visual != SamplePadVisualState.EMPTY) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(
                        when (visual) {
                            SamplePadVisualState.PLAYING -> BpmHardwareColors.LedGreen
                            SamplePadVisualState.UNAVAILABLE -> BpmHardwareColors.LedRed
                            else -> modeAccent
                        }
                    )
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${pad.padIndex + 1}",
                color = numberColor,
                fontFamily = FontFamily.Monospace,
                fontSize = if (dense) 11.sp else metrics.bodyFontSp.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
            if (!dense && pad.hasAssignedSample) {
                Text(
                    text = pad.displayName(),
                    color = BpmHardwareColors.LcdDigits,
                    fontSize = metrics.microFontSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SampleTransportKey(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    enabled: Boolean,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .height(height)
            .bpmBeveledKeycap(
                topColor = BpmHardwareColors.KeySilverTop,
                midColor = BpmHardwareColors.KeySilverMid,
                bottomColor = BpmHardwareColors.KeySilverBottom,
                cornerRadius = 3.dp,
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
            tint = if (enabled) accent else BpmHardwareColors.SilkscreenDisabled,
            modifier = Modifier.size(11.dp)
        )
    }
}
