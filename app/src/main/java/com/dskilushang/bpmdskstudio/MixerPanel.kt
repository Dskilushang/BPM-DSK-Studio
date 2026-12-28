package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.components.TempoSegmentedRail
import com.dskilushang.bpmdskstudio.ui.components.TempoVerticalFader
import com.dskilushang.bpmdskstudio.ui.components.TempoVuMeter
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import com.dskilushang.bpmdskstudio.ui.theme.bpmBeveledKeycap
import com.dskilushang.bpmdskstudio.ui.theme.bpmBrushedFaceplate
import com.dskilushang.bpmdskstudio.ui.theme.bpmRecessedLcd
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Backward-compatible aliases kept for any callers referencing legacy palette symbols
internal val DeckAAccent get() = TempoDecksColors.DeckAAccent
internal val DeckBAccent get() = TempoDecksColors.DeckBAccent
internal val ConsoleBg get() = TempoDecksColors.ConsoleBg
internal val PanelSurface get() = TempoDecksColors.PanelSurface
internal val PanelElevated get() = TempoDecksColors.PanelElevated
internal val PanelBorder get() = TempoDecksColors.PanelBorder
internal val DangerAccent get() = TempoDecksColors.DangerAccent
internal val SuccessAccent get() = TempoDecksColors.SuccessAccent

private enum class CenterCompactTab { PADS, FADE, MIX, EQ }
private enum class CenterLargeMode { BPM_STACK, MIX_VU, EQ }

/**
 * Authentic ALCATECH BPM Studio Pro Center Column hosted between PLAYER A and PLAYER B.
 *
 * - On tablets & phones with collapsed workspace: displays SAMPLE PLAYER directly above
 *   CROSS FADE simultaneously in a brushed Silver/Titanium rack, with quick switches to MIX/VU & EQ.
 * - On height-constrained phones with open workspace (Z2453 800x360 dp): provides compact
 *   PADS / FADE / MIX / EQ hardware tabs while keeping the single-row metallic CrossfadeQuickDock
 *   (`[ A->B | A---B | B->A ]`) permanently reachable in 1 tap.
 */
@Composable
internal fun MixerPanel(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    samplePads: List<SamplePadConfig>,
    compact: Boolean,
    workspaceOpen: Boolean,
    onDeckAVolumeChange: (Float) -> Unit,
    onDeckBVolumeChange: (Float) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onCrossfaderChange: (Float) -> Unit,
    onFadeCurveChange: (AutoFadeCurve) -> Unit,
    onFadeDurationChange: (Float) -> Unit,
    onStartAutoFadeDirection: (AutoFadeDirection) -> Unit,
    onCancelAutoFade: () -> Unit,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    onLoadSamplePad: (Int) -> Unit,
    onTriggerSamplePad: (Int) -> Unit,
    onReleaseSamplePad: (Int) -> Unit,
    onStopSamplePad: (Int) -> Unit,
    onStopAllSamplePads: () -> Unit,
    onSamplePadVolumeChange: (Int, Float) -> Unit,
    onSamplePadModeChange: (Int, SampleTriggerMode) -> Unit,
    onClearSamplePad: (Int) -> Unit,
    onToggleDeckAMute: () -> Unit = {},
    onToggleDeckBMute: () -> Unit = {},
    onToggleMasterMute: () -> Unit = {},
    onToggleDeckAPfl: () -> Unit = {},
    onToggleDeckBPfl: () -> Unit = {},
    onToggleSamplePfl: () -> Unit = {},
    onToggleMasterAgc: () -> Unit = {},
    onToggleAutoFadeWait: () -> Unit = {},
    onToggleDeckEqEnabled: (Int) -> Unit = {},
    onResetDeckEq: (Int) -> Unit = { onResetEq() },
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val simultaneousStack = metrics.showSimultaneousSampleAndCrossfade(workspaceOpen)
    var compactTab by remember { mutableStateOf(CenterCompactTab.PADS) }
    var largeMode by remember { mutableStateOf(CenterLargeMode.BPM_STACK) }

    Column(
        modifier = modifier
            .testTag("central_console_column")
            .fillMaxHeight()
            .bpmBrushedFaceplate(
                cornerRadius = 6.dp,
                activeAccent = if (state.autoFadeActive) BpmHardwareColors.LedGreen.copy(alpha = 0.80f) else null
            )
    ) {
        // Metallic dual-channel accent trim
        Row(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(BpmHardwareColors.LcdAmber.copy(alpha = 0.70f)))
            Box(Modifier.weight(1f).fillMaxHeight().background(BpmHardwareColors.LcdCurveCyan.copy(alpha = 0.70f)))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 4.dp else 6.dp,
                    vertical = if (compact && workspaceOpen) 3.dp else 4.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (compact && workspaceOpen) 3.dp else 4.dp)
        ) {
            if (simultaneousStack) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TempoSegmentedRail {
                        TempoActionButton(
                            label = "PADS+FADE",
                            accent = BpmHardwareColors.LcdAmber,
                            style = TempoButtonStyle.PILL,
                            active = largeMode == CenterLargeMode.BPM_STACK,
                            height = 20.dp,
                            horizontalPadding = 5.dp,
                            onClick = { largeMode = CenterLargeMode.BPM_STACK }
                        )
                        TempoActionButton(
                            label = "MIX/VU",
                            accent = BpmHardwareColors.LcdCurveCyan,
                            style = TempoButtonStyle.PILL,
                            active = largeMode == CenterLargeMode.MIX_VU,
                            height = 20.dp,
                            horizontalPadding = 5.dp,
                            onClick = { largeMode = CenterLargeMode.MIX_VU }
                        )
                        TempoActionButton(
                            label = "EQ",
                            accent = BpmHardwareColors.LedGreen,
                            style = TempoButtonStyle.PILL,
                            active = largeMode == CenterLargeMode.EQ,
                            height = 20.dp,
                            horizontalPadding = 5.dp,
                            onClick = { largeMode = CenterLargeMode.EQ }
                        )
                    }
                    if (largeMode == CenterLargeMode.EQ) {
                        TempoActionButton(
                            label = "0dB",
                            accent = BpmHardwareColors.SilkscreenText,
                            style = TempoButtonStyle.PILL,
                            height = 20.dp,
                            horizontalPadding = 5.dp,
                            onClick = onResetEq
                        )
                    }
                }

                when (largeMode) {
                    CenterLargeMode.BPM_STACK -> {
                        val denseSimultaneous = metrics.upperConsoleHeightDp(workspaceOpen) < 310f
                        CentralSamplePlayerPanel(
                            pads = samplePads,
                            compact = compact,
                            dense = denseSimultaneous,
                            onLoadPad = onLoadSamplePad,
                            onTriggerPad = onTriggerSamplePad,
                            onReleasePad = onReleaseSamplePad,
                            onStopPad = onStopSamplePad,
                            onStopAllPads = onStopAllSamplePads,
                            onVolumeChange = onSamplePadVolumeChange,
                            onModeChange = onSamplePadModeChange,
                            onClearPad = onClearSamplePad,
                            modifier = Modifier
                                .weight(if (denseSimultaneous) 0.50f else 0.54f)
                                .fillMaxWidth()
                        )
                        BpmCrossfadePanel(
                            state = state,
                            telemetry = telemetry,
                            compact = compact,
                            dense = denseSimultaneous,
                            onCrossfaderChange = onCrossfaderChange,
                            onFadeCurveChange = onFadeCurveChange,
                            onFadeDurationChange = onFadeDurationChange,
                            onStartAutoFadeDirection = onStartAutoFadeDirection,
                            onCancelAutoFade = onCancelAutoFade,
                            onToggleAutoFadeWait = onToggleAutoFadeWait,
                            modifier = Modifier
                                .weight(if (denseSimultaneous) 0.50f else 0.46f)
                                .fillMaxWidth()
                        )
                    }

                    CenterLargeMode.MIX_VU -> {
                        BpmStudioMixerRack(
                            state = state,
                            telemetry = telemetry,
                            samplePads = samplePads,
                            compact = true,
                            onDeckAVolumeChange = onDeckAVolumeChange,
                            onDeckBVolumeChange = onDeckBVolumeChange,
                            onMasterVolumeChange = onMasterVolumeChange,
                            onToggleDeckAMute = onToggleDeckAMute,
                            onToggleDeckBMute = onToggleDeckBMute,
                            onToggleMasterMute = onToggleMasterMute,
                            onDeckGainChange = onDeckGainChange,
                            onSamplePadVolumeChange = onSamplePadVolumeChange,
                            onStopAllSamplePads = onStopAllSamplePads,
                            onToggleDeckAPfl = onToggleDeckAPfl,
                            onToggleDeckBPfl = onToggleDeckBPfl,
                            onToggleSamplePfl = onToggleSamplePfl,
                            onToggleMasterAgc = onToggleMasterAgc,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        CrossfadeQuickDock(
                            state = state,
                            telemetry = telemetry,
                            compact = compact,
                            onCrossfaderChange = onCrossfaderChange,
                            onStartAutoFadeDirection = onStartAutoFadeDirection,
                            onCancelAutoFade = onCancelAutoFade
                        )
                    }

                    CenterLargeMode.EQ -> {
                        BpmStudioEqualizerRack(
                            deckAEq = state.deckAEq,
                            deckBEq = state.deckBEq,
                            telemetry = telemetry,
                            compact = true,
                            onDeckGainChange = onDeckGainChange,
                            onDeckEqChange = onDeckEqChange,
                            onToggleDeckEqEnabled = onToggleDeckEqEnabled,
                            onResetDeckEq = onResetDeckEq,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        CrossfadeQuickDock(
                            state = state,
                            telemetry = telemetry,
                            compact = compact,
                            onCrossfaderChange = onCrossfaderChange,
                            onStartAutoFadeDirection = onStartAutoFadeDirection,
                            onCancelAutoFade = onCancelAutoFade
                        )
                    }
                }
            } else {
                // CONSTRAINED SMALL-SCREEN ADAPTATION (Z2453 800x360 dp with lower workspace OPEN)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TempoSegmentedRail(modifier = Modifier.weight(1f)) {
                        CompactCenterTabButton(
                            label = "PADS",
                            accent = BpmHardwareColors.LedGreen,
                            active = compactTab == CenterCompactTab.PADS,
                            onClick = { compactTab = CenterCompactTab.PADS },
                            modifier = Modifier.testTag("center_tab_pads").weight(1f)
                        )
                        CompactCenterTabButton(
                            label = if (state.autoFadeActive) "FADE●" else "FADE",
                            accent = BpmHardwareColors.LcdAmber,
                            active = compactTab == CenterCompactTab.FADE,
                            onClick = { compactTab = CenterCompactTab.FADE },
                            modifier = Modifier.testTag("center_tab_fade").weight(1f)
                        )
                        CompactCenterTabButton(
                            label = "MIX",
                            accent = BpmHardwareColors.LcdCurveCyan,
                            active = compactTab == CenterCompactTab.MIX,
                            onClick = { compactTab = CenterCompactTab.MIX },
                            modifier = Modifier.testTag("center_tab_mix").weight(1f)
                        )
                        CompactCenterTabButton(
                            label = "EQ",
                            accent = BpmHardwareColors.LcdDigits,
                            active = compactTab == CenterCompactTab.EQ,
                            onClick = { compactTab = CenterCompactTab.EQ },
                            modifier = Modifier.testTag("center_tab_eq").weight(1f)
                        )
                    }
                    if (compactTab == CenterCompactTab.EQ) {
                        TempoActionButton(
                            label = "0dB",
                            accent = BpmHardwareColors.SilkscreenText,
                            style = TempoButtonStyle.PILL,
                            height = 19.dp,
                            horizontalPadding = 4.dp,
                            onClick = onResetEq
                        )
                    }
                }

                when (compactTab) {
                    CenterCompactTab.PADS -> {
                        CentralSamplePlayerPanel(
                            pads = samplePads,
                            compact = true,
                            dense = true,
                            onLoadPad = onLoadSamplePad,
                            onTriggerPad = onTriggerSamplePad,
                            onReleasePad = onReleaseSamplePad,
                            onStopPad = onStopSamplePad,
                            onStopAllPads = onStopAllSamplePads,
                            onVolumeChange = onSamplePadVolumeChange,
                            onModeChange = onSamplePadModeChange,
                            onClearPad = onClearSamplePad,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    CenterCompactTab.FADE -> {
                        BpmCrossfadePanel(
                            state = state,
                            telemetry = telemetry,
                            compact = true,
                            dense = true,
                            includeManualDock = false,
                            onCrossfaderChange = onCrossfaderChange,
                            onFadeCurveChange = onFadeCurveChange,
                            onFadeDurationChange = onFadeDurationChange,
                            onStartAutoFadeDirection = onStartAutoFadeDirection,
                            onCancelAutoFade = onCancelAutoFade,
                            onToggleAutoFadeWait = onToggleAutoFadeWait,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    CenterCompactTab.MIX -> {
                        BpmStudioMixerRack(
                            state = state,
                            telemetry = telemetry,
                            samplePads = samplePads,
                            compact = true,
                            onDeckAVolumeChange = onDeckAVolumeChange,
                            onDeckBVolumeChange = onDeckBVolumeChange,
                            onMasterVolumeChange = onMasterVolumeChange,
                            onToggleDeckAMute = onToggleDeckAMute,
                            onToggleDeckBMute = onToggleDeckBMute,
                            onToggleMasterMute = onToggleMasterMute,
                            onDeckGainChange = onDeckGainChange,
                            onSamplePadVolumeChange = onSamplePadVolumeChange,
                            onStopAllSamplePads = onStopAllSamplePads,
                            onToggleDeckAPfl = onToggleDeckAPfl,
                            onToggleDeckBPfl = onToggleDeckBPfl,
                            onToggleSamplePfl = onToggleSamplePfl,
                            onToggleMasterAgc = onToggleMasterAgc,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    CenterCompactTab.EQ -> {
                        BpmStudioEqualizerRack(
                            deckAEq = state.deckAEq,
                            deckBEq = state.deckBEq,
                            telemetry = telemetry,
                            compact = true,
                            onDeckGainChange = onDeckGainChange,
                            onDeckEqChange = onDeckEqChange,
                            onToggleDeckEqEnabled = onToggleDeckEqEnabled,
                            onResetDeckEq = onResetDeckEq,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }

                // Always-visible Crossfader + Direct 1-tap A->B and B->A triggers (zero menu traversal)
                CrossfadeQuickDock(
                    state = state,
                    telemetry = telemetry,
                    compact = true,
                    onCrossfaderChange = onCrossfaderChange,
                    onStartAutoFadeDirection = onStartAutoFadeDirection,
                    onCancelAutoFade = onCancelAutoFade
                )
            }
        }
    }
}

@Composable
private fun CompactCenterTabButton(
    label: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier
            .height(17.dp)
            .bpmBeveledKeycap(
                topColor = if (active) BpmHardwareColors.KeySilverTop else BpmHardwareColors.TitaniumLow,
                midColor = if (active) BpmHardwareColors.KeySilverMid else BpmHardwareColors.TitaniumDeep,
                bottomColor = if (active) BpmHardwareColors.KeySilverBottom else BpmHardwareColors.GrooveBg,
                borderColor = if (active) accent else BpmHardwareColors.RimDark,
                cornerRadius = 3.dp,
                enabled = true
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) accent else BpmHardwareColors.SilkscreenSubtle,
            fontSize = metrics.microFontSp.sp,
            fontWeight = if (active) FontWeight.Black else FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Module 3 — Authentic ALCATECH BPM Studio Pro CROSS FADE / AUTO FADER module:
 * - Brushed Silver/Titanium faceplate
 * - 5 real JUCE fade curves (LIN / PWR / SMT / CUT / S-C)
 * - Recessed deep-navy LCD with large duration readout + mathematical crossfade curve plot + live playhead
 * - Calibrated FADE TIME metallic slider (1..30 s)
 * - Calibrated MANUAL FADE metallic crossfader (A..B)
 * - Direct 1-tap A -> B | W (disabled) | B -> A Auto Fade controls (+ STOP cancel when active)
 */
@Composable
private fun BpmCrossfadePanel(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    compact: Boolean,
    dense: Boolean,
    includeManualDock: Boolean = true,
    onCrossfaderChange: (Float) -> Unit,
    onFadeCurveChange: (AutoFadeCurve) -> Unit,
    onFadeDurationChange: (Float) -> Unit,
    onStartAutoFadeDirection: (AutoFadeDirection) -> Unit,
    onCancelAutoFade: () -> Unit,
    onToggleAutoFadeWait: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val btnH = if (dense) 20.dp else 23.dp
    val sliderH = if (dense) 14.dp else 18.dp

    Column(
        modifier = modifier
            .testTag("central_crossfade_panel")
            .fillMaxWidth()
            .bpmBrushedFaceplate(
                cornerRadius = 5.dp,
                activeAccent = if (state.autoFadeActive) BpmHardwareColors.LedGreen.copy(alpha = 0.78f) else null
            )
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (dense) 3.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp)
    ) {
        // Engraved Header + Duration Readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "CROSS FADE",
                color = BpmHardwareColors.SilkscreenText,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp,
                maxLines = 1
            )
            Text(
                text = String.format(Locale.US, "%.1fs", state.fadeDurationSeconds),
                color = BpmHardwareColors.LcdAmber,
                fontFamily = FontFamily.Monospace,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }

        // All 5 Real JUCE Auto Fade Curves (1-tap hardware selector)
        TempoSegmentedRail(modifier = Modifier.testTag("crossfade_curves_rail").fillMaxWidth()) {
            AutoFadeCurve.values().forEach { curve ->
                val selected = state.fadeCurve == curve
                Box(
                    modifier = Modifier
                        .testTag("fade_curve_${curve.name.lowercase(Locale.ROOT)}")
                        .weight(1f)
                        .height(if (dense) 17.dp else 20.dp)
                        .bpmBeveledKeycap(
                            topColor = if (selected) BpmHardwareColors.KeySilverTop else BpmHardwareColors.TitaniumLow,
                            midColor = if (selected) BpmHardwareColors.KeySilverMid else BpmHardwareColors.TitaniumDeep,
                            bottomColor = if (selected) BpmHardwareColors.KeySilverBottom else BpmHardwareColors.GrooveBg,
                            borderColor = if (selected) BpmHardwareColors.LcdAmber else BpmHardwareColors.RimDark,
                            cornerRadius = 3.dp
                        )
                        .clickable { onFadeCurveChange(curve) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = curve.shortLabel,
                        color = if (selected) BpmHardwareColors.LcdAmber else BpmHardwareColors.SilkscreenSubtle,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Authentic BPM Studio Pro Recessed Crossfade LCD: Curve Plot + Live Gains / Duration
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            FadeCurvePreviewCanvas(
                curve = state.fadeCurve,
                crossfaderProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoFadeGainReadout(telemetry = telemetry)
                if (state.autoFadeActive) {
                    AutoFadePercentReadout(telemetry = telemetry)
                }
            }
        }

        // Calibrated FADE TIME Slider (1..30 s)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "TIME",
                color = BpmHardwareColors.SilkscreenSubtle,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            TempoHorizontalSlider(
                valueProvider = { state.fadeDurationSeconds },
                valueRange = DjConsoleMath.MIN_AUTO_FADE_SECONDS..DjConsoleMath.MAX_AUTO_FADE_SECONDS,
                accent = BpmHardwareColors.LcdAmber,
                resetValue = DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS,
                showTicks = true,
                onValueChange = { onFadeDurationChange(it.roundToInt().toFloat()) },
                modifier = Modifier
                    .testTag("fade_time_slider")
                    .weight(1f)
                    .height(sliderH)
            )
            Text(
                text = "${state.fadeDurationSeconds.roundToInt()}s",
                color = BpmHardwareColors.LcdAmber,
                fontFamily = FontFamily.Monospace,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.width(24.dp),
                textAlign = TextAlign.End,
                maxLines = 1
            )
        }

        if (includeManualDock) {
            if (state.autoFadeActive) {
                AutoFadeProgressBar(telemetry = telemetry)
            }

            // Calibrated MANUAL FADE Metallic Crossfader (A · 0 · B)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "A",
                    color = BpmHardwareColors.LcdAmber,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
                TempoHorizontalSlider(
                    valueProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                    valueRange = 0f..1f,
                    accent = BpmHardwareColors.LcdAmber,
                    secondaryAccent = BpmHardwareColors.LcdCurveCyan,
                    centerMark = 0.5f,
                    resetValue = 0.5f,
                    showTicks = true,
                    onValueChange = onCrossfaderChange,
                    modifier = Modifier
                        .testTag("manual_crossfader")
                        .weight(1f)
                        .height(sliderH + 2.dp)
                )
                Text(
                    text = "B",
                    color = BpmHardwareColors.LcdCurveCyan,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
            }

            // Direct 1-Tap Auto Fade Bar: [ A -> B ] [ W* ] [ B -> A ] (or [ STOP ] when active)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TempoActionButton(
                    label = "A → B",
                    accent = BpmHardwareColors.LcdAmber,
                    style = TempoButtonStyle.PILL,
                    active = state.autoFadeActive && state.fadeDirection == AutoFadeDirection.A_TO_B,
                    height = btnH,
                    horizontalPadding = 4.dp,
                    onClick = { onStartAutoFadeDirection(AutoFadeDirection.A_TO_B) },
                    modifier = Modifier
                        .testTag("autofade_a_to_b")
                        .weight(1f)
                )
                if (state.autoFadeActive) {
                    TempoActionButton(
                        label = "STOP",
                        accent = BpmHardwareColors.LedRed,
                        style = TempoButtonStyle.PILL,
                        active = true,
                        height = btnH,
                        horizontalPadding = 4.dp,
                        onClick = onCancelAutoFade,
                        modifier = Modifier
                            .testTag("autofade_stop")
                            .weight(0.85f)
                    )
                } else {
                    TempoActionButton(
                        label = "W",
                        accent = BpmHardwareColors.LcdAmber,
                        style = TempoButtonStyle.PILL,
                        active = state.autoFadeAutoStartDeck,
                        height = btnH,
                        horizontalPadding = 4.dp,
                        onClick = onToggleAutoFadeWait,
                        modifier = Modifier
                            .testTag("autofade_wait_toggle")
                            .width(26.dp)
                    )
                }
                TempoActionButton(
                    label = "B → A",
                    accent = BpmHardwareColors.LcdCurveCyan,
                    style = TempoButtonStyle.PILL,
                    active = state.autoFadeActive && state.fadeDirection == AutoFadeDirection.B_TO_A,
                    height = btnH,
                    horizontalPadding = 4.dp,
                    onClick = { onStartAutoFadeDirection(AutoFadeDirection.B_TO_A) },
                    modifier = Modifier
                        .testTag("autofade_b_to_a")
                        .weight(1f)
                )
            }
        }
    }
}

/**
 * Always-visible metallic Crossfade dock for compact Z2453 mode & MIX/EQ utility views.
 * Exposes MANUAL FADE + both direct 1-tap A -> B and B -> A buttons without any menu.
 */
@Composable
private fun CrossfadeQuickDock(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    compact: Boolean,
    onCrossfaderChange: (Float) -> Unit,
    onStartAutoFadeDirection: (AutoFadeDirection) -> Unit,
    onCancelAutoFade: () -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val btnH = if (compact) 21.dp else 22.dp

    Column(
        modifier = Modifier
            .testTag("crossfade_quick_dock")
            .fillMaxWidth()
            .bpmBrushedFaceplate(
                cornerRadius = 4.dp,
                activeAccent = if (state.autoFadeActive) BpmHardwareColors.LedGreen.copy(alpha = 0.78f) else null
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (state.autoFadeActive) {
            AutoFadeProgressBar(telemetry = telemetry)
        }

        if (compact) {
            // Single ergonomic metallic bar on Z2453: [A->B]  A[---]B  [B->A] (+ STOP when fading)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                TempoActionButton(
                    label = "A→B",
                    accent = BpmHardwareColors.LcdAmber,
                    style = TempoButtonStyle.PILL,
                    active = state.autoFadeActive && state.fadeDirection == AutoFadeDirection.A_TO_B,
                    height = btnH,
                    horizontalPadding = 4.dp,
                    onClick = { onStartAutoFadeDirection(AutoFadeDirection.A_TO_B) },
                    modifier = Modifier.testTag("autofade_a_to_b")
                )
                if (state.autoFadeActive) {
                    AutoFadePercentReadout(telemetry = telemetry)
                    TempoActionButton(
                        label = "STOP",
                        accent = BpmHardwareColors.LedRed,
                        style = TempoButtonStyle.PILL,
                        active = true,
                        height = btnH,
                        horizontalPadding = 4.dp,
                        onClick = onCancelAutoFade,
                        modifier = Modifier.testTag("autofade_stop")
                    )
                }
                TempoHorizontalSlider(
                    valueProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                    valueRange = 0f..1f,
                    accent = BpmHardwareColors.LcdAmber,
                    secondaryAccent = BpmHardwareColors.LcdCurveCyan,
                    centerMark = 0.5f,
                    resetValue = 0.5f,
                    showTicks = true,
                    onValueChange = onCrossfaderChange,
                    modifier = Modifier
                        .testTag("manual_crossfader")
                        .weight(1f)
                        .height(btnH)
                )
                TempoActionButton(
                    label = "B→A",
                    accent = BpmHardwareColors.LcdCurveCyan,
                    style = TempoButtonStyle.PILL,
                    active = state.autoFadeActive && state.fadeDirection == AutoFadeDirection.B_TO_A,
                    height = btnH,
                    horizontalPadding = 4.dp,
                    onClick = { onStartAutoFadeDirection(AutoFadeDirection.B_TO_A) },
                    modifier = Modifier.testTag("autofade_b_to_a")
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TempoActionButton(
                    label = "A → B",
                    accent = BpmHardwareColors.LcdAmber,
                    style = TempoButtonStyle.PILL,
                    active = state.autoFadeActive && state.fadeDirection == AutoFadeDirection.A_TO_B,
                    height = btnH,
                    horizontalPadding = 4.dp,
                    onClick = { onStartAutoFadeDirection(AutoFadeDirection.A_TO_B) },
                    modifier = Modifier
                        .testTag("autofade_a_to_b")
                        .weight(1f)
                )
                if (state.autoFadeActive) {
                    AutoFadePercentReadout(telemetry = telemetry)
                    TempoActionButton(
                        label = "STOP",
                        accent = BpmHardwareColors.LedRed,
                        style = TempoButtonStyle.PILL,
                        active = true,
                        height = btnH,
                        horizontalPadding = 5.dp,
                        onClick = onCancelAutoFade,
                        modifier = Modifier.testTag("autofade_stop")
                    )
                } else {
                    Text(
                        text = "${state.fadeCurve.shortLabel}·${state.fadeDurationSeconds.roundToInt()}s",
                        color = BpmHardwareColors.SilkscreenSubtle,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                TempoActionButton(
                    label = "B → A",
                    accent = BpmHardwareColors.LcdCurveCyan,
                    style = TempoButtonStyle.PILL,
                    active = state.autoFadeActive && state.fadeDirection == AutoFadeDirection.B_TO_A,
                    height = btnH,
                    horizontalPadding = 4.dp,
                    onClick = { onStartAutoFadeDirection(AutoFadeDirection.B_TO_A) },
                    modifier = Modifier
                        .testTag("autofade_b_to_a")
                        .weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "A",
                    color = BpmHardwareColors.LcdAmber,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
                TempoHorizontalSlider(
                    valueProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                    valueRange = 0f..1f,
                    accent = BpmHardwareColors.LcdAmber,
                    secondaryAccent = BpmHardwareColors.LcdCurveCyan,
                    centerMark = 0.5f,
                    resetValue = 0.5f,
                    showTicks = true,
                    onValueChange = onCrossfaderChange,
                    modifier = Modifier
                        .testTag("manual_crossfader")
                        .weight(1f)
                        .height(metrics.sliderHeightDp.dp)
                )
                Text(
                    text = "B",
                    color = BpmHardwareColors.LcdCurveCyan,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun AutoFadePercentReadout(telemetry: StudioTelemetryState) {
    val metrics = LocalConsoleMetrics.current
    Text(
        text = "${(telemetry.autoFadeProgress * 100f).roundToInt()}%",
        color = BpmHardwareColors.LedGreen,
        fontFamily = FontFamily.Monospace,
        fontSize = metrics.microFontSp.sp,
        fontWeight = FontWeight.Black
    )
}

@Composable
private fun AutoFadeProgressBar(telemetry: StudioTelemetryState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(BpmHardwareColors.GrooveBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(telemetry.autoFadeProgress.coerceIn(0f, 1f))
                .background(BpmHardwareColors.LedGreen)
        )
    }
}

@Composable
private fun AutoFadeGainReadout(telemetry: StudioTelemetryState) {
    val metrics = LocalConsoleMetrics.current
    Text(
        text = "A:${(telemetry.appliedFadeGainA * 100f).roundToInt()}% B:${(telemetry.appliedFadeGainB * 100f).roundToInt()}%",
        color = BpmHardwareColors.LcdDigits,
        fontFamily = FontFamily.Monospace,
        fontSize = metrics.microFontSp.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

@Composable
private fun FadeCurvePreviewCanvas(
    curve: AutoFadeCurve,
    crossfaderProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.bpmRecessedLcd(cornerRadius = 3.dp)
    ) {
        val pad = 4.dp.toPx()
        val w = (size.width - pad * 2f).coerceAtLeast(1f)
        val h = (size.height - pad * 2f).coerceAtLeast(1f)
        val steps = 40

        drawLine(
            color = BpmHardwareColors.LcdGrid,
            start = Offset(pad + w * 0.5f, pad),
            end = Offset(pad + w * 0.5f, pad + h),
            strokeWidth = 0.9.dp.toPx()
        )
        drawLine(
            color = BpmHardwareColors.LcdGrid,
            start = Offset(pad, pad + h * 0.5f),
            end = Offset(pad + w, pad + h * 0.5f),
            strokeWidth = 0.9.dp.toPx()
        )

        val pathA = Path()
        val pathB = Path()
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val (gA, gB) = DjConsoleMath.evaluateFadeCurve(curve, t)
            val x = pad + t * w
            val yA = pad + (1f - gA.coerceIn(0f, 1f)) * h
            val yB = pad + (1f - gB.coerceIn(0f, 1f)) * h
            if (i == 0) {
                pathA.moveTo(x, yA)
                pathB.moveTo(x, yB)
            } else {
                pathA.lineTo(x, yA)
                pathB.lineTo(x, yB)
            }
        }
        drawPath(pathA, color = BpmHardwareColors.LcdCurveAmber, style = Stroke(width = 1.8.dp.toPx()))
        drawPath(pathB, color = BpmHardwareColors.LcdCurveBlue, style = Stroke(width = 1.8.dp.toPx()))

        val cx = pad + crossfaderProvider().coerceIn(0f, 1f) * w
        drawLine(
            color = BpmHardwareColors.LcdDigits.copy(alpha = 0.90f),
            start = Offset(cx, pad),
            end = Offset(cx, pad + h),
            strokeWidth = 1.3.dp.toPx()
        )
        drawCircle(
            color = BpmHardwareColors.LcdDigits,
            radius = 2.5.dp.toPx(),
            center = Offset(cx, pad + 2.dp.toPx())
        )
    }
}

@Composable
internal fun MixerEqMatrix(
    deckAEq: DeckEqState,
    deckBEq: DeckEqState,
    compact: Boolean,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) TempoDecksSpacing.Sm else 10.dp)
    ) {
        DeckEqColumn(
            title = "EQ A",
            eq = deckAEq,
            accent = BpmHardwareColors.LcdAmber,
            compact = compact,
            onGainChange = { onDeckGainChange(0, it) },
            onHighChange = { onDeckEqChange(0, 2, it) },
            onMidChange = { onDeckEqChange(0, 1, it) },
            onLowChange = { onDeckEqChange(0, 0, it) },
            modifier = Modifier.weight(1f)
        )
        DeckEqColumn(
            title = "EQ B",
            eq = deckBEq,
            accent = BpmHardwareColors.LcdCurveCyan,
            compact = compact,
            onGainChange = { onDeckGainChange(1, it) },
            onHighChange = { onDeckEqChange(1, 2, it) },
            onMidChange = { onDeckEqChange(1, 1, it) },
            onLowChange = { onDeckEqChange(1, 0, it) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DeckEqColumn(
    title: String,
    eq: DeckEqState,
    accent: Color,
    compact: Boolean,
    onGainChange: (Float) -> Unit,
    onHighChange: (Float) -> Unit,
    onMidChange: (Float) -> Unit,
    onLowChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 4.dp)
    ) {
        Text(
            text = title,
            color = accent,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
        EqBandRow("GN", eq.gainDb, -12f..12f, accent, compact, onGainChange)
        EqBandRow("HI", eq.highDb, -18f..12f, accent, compact, onHighChange)
        EqBandRow("MD", eq.midDb, -18f..12f, accent, compact, onMidChange)
        EqBandRow("LO", eq.lowDb, -18f..12f, accent, compact, onLowChange)
    }
}

@Composable
private fun EqBandRow(
    label: String,
    valueDb: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    compact: Boolean,
    onValueChange: (Float) -> Unit
) {
    val metrics = LocalConsoleMetrics.current
    val modified = abs(valueDb) >= 0.5f
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = if (modified) accent else BpmHardwareColors.SilkscreenSubtle,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(if (compact) 18.dp else 24.dp),
            maxLines = 1
        )
        TempoHorizontalSlider(
            valueProvider = { valueDb },
            valueRange = range,
            accent = accent,
            centerMark = 0f,
            resetValue = 0f,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .height(if (compact) 17.dp else metrics.eqSliderHeightDp.dp)
        )
        Text(
            text = DjConsoleMath.formatDb(valueDb),
            color = if (modified) BpmHardwareColors.LcdDigits else BpmHardwareColors.SilkscreenSubtle,
            fontFamily = FontFamily.Monospace,
            fontSize = metrics.microFontSp.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(if (compact) 28.dp else 34.dp),
            maxLines = 1
        )
    }
}

@Composable
internal fun DjVerticalFader(
    value: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    resetValue: Float = 0.85f,
    modifier: Modifier = Modifier
) {
    TempoVerticalFader(
        value = value,
        accent = accent,
        onValueChange = onValueChange,
        resetValue = resetValue,
        modifier = modifier
    )
}

@Composable
internal fun DjVuMeter(
    level: Float,
    modifier: Modifier = Modifier
) {
    TempoVuMeter(
        levelProvider = { level },
        modifier = modifier
    )
}

@Composable
internal fun DjHorizontalSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color,
    secondaryAccent: Color? = null,
    centerMark: Float? = null,
    markerValue: Float? = null,
    resetValue: Float? = null,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    TempoHorizontalSlider(
        valueProvider = { value },
        valueRange = valueRange,
        accent = accent,
        secondaryAccent = secondaryAccent,
        centerMark = centerMark,
        markerValue = markerValue,
        resetValue = resetValue,
        enabled = enabled,
        onValueChange = onValueChange,
        modifier = modifier
    )
}

@Composable
internal fun MiniPillButton(
    label: String,
    active: Boolean,
    accent: Color,
    height: Dp = 22.dp,
    onClick: () -> Unit
) {
    TempoActionButton(
        label = label,
        accent = accent,
        style = TempoButtonStyle.PILL,
        active = active,
        height = height,
        onClick = onClick
    )
}
