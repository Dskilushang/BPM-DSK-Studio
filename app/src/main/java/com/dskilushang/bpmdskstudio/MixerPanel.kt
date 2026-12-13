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
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Backward-compatible aliases pointing to the centralized Tempo Decks Design System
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
 * Faithful BPM Studio Pro Center Column hosted between PLAYER A and PLAYER B.
 *
 * - On large screens / tablets (and phones when the lower workspace is collapsed):
 *   displays SAMPLE PLAYER on top and CROSSFADE directly below simultaneously (exact BPM Studio Pro stack),
 *   with quick utility toggle to access MIX/VU faders or EQ.
 * - On height-constrained phones with lower workspace open (e.g. Z2453 800x360 dp):
 *   provides the compact PADS / FADE / MIX / EQ selector while keeping MANUAL FADE and
 *   direct 1-tap A->B and B->A Auto Fade buttons permanently visible at the bottom.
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
            .clip(RoundedCornerShape(TempoDecksRadii.Lg))
            .background(TempoDecksColors.PanelSurface)
            .border(
                width = if (state.autoFadeActive) 1.5.dp else 1.dp,
                color = if (state.autoFadeActive) TempoDecksColors.SuccessAccent.copy(alpha = 0.72f) else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Lg)
            )
    ) {
        // Subtle dual-tone top accent bar (Deck A Amber | Deck B Cyan)
        Row(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(TempoDecksColors.DeckAAccent.copy(alpha = 0.55f)))
            Box(Modifier.weight(1f).fillMaxHeight().background(TempoDecksColors.DeckBAccent.copy(alpha = 0.55f)))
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
                // NOMINAL BPM STUDIO PRO ARCHITECTURE: SAMPLE PLAYER + CROSSFADE SIMULTANEOUSLY
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TempoSegmentedRail {
                        TempoActionButton(
                            label = "PADS+FADE",
                            accent = TempoDecksColors.DeckAAccent,
                            style = TempoButtonStyle.PILL,
                            active = largeMode == CenterLargeMode.BPM_STACK,
                            height = 20.dp,
                            horizontalPadding = 5.dp,
                            onClick = { largeMode = CenterLargeMode.BPM_STACK }
                        )
                        TempoActionButton(
                            label = "MIX/VU",
                            accent = TempoDecksColors.DeckBAccent,
                            style = TempoButtonStyle.PILL,
                            active = largeMode == CenterLargeMode.MIX_VU,
                            height = 20.dp,
                            horizontalPadding = 5.dp,
                            onClick = { largeMode = CenterLargeMode.MIX_VU }
                        )
                        TempoActionButton(
                            label = "EQ",
                            accent = TempoDecksColors.SuccessAccent,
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
                            accent = TempoDecksColors.TextMuted,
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
                            modifier = Modifier
                                .weight(if (denseSimultaneous) 0.50f else 0.46f)
                                .fillMaxWidth()
                        )
                    }

                    CenterLargeMode.MIX_VU -> {
                        MixerChannelFadersRow(
                            state = state,
                            telemetry = telemetry,
                            onDeckAVolumeChange = onDeckAVolumeChange,
                            onMasterVolumeChange = onMasterVolumeChange,
                            onDeckBVolumeChange = onDeckBVolumeChange,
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
                        MixerEqMatrix(
                            deckAEq = state.deckAEq,
                            deckBEq = state.deckBEq,
                            compact = compact,
                            onDeckGainChange = onDeckGainChange,
                            onDeckEqChange = onDeckEqChange,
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
                // CONSTRAINED SMALL-SCREEN ADAPTATION (e.g. Z2453 800x360 dp with lower workspace OPEN)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TempoSegmentedRail(modifier = Modifier.weight(1f)) {
                        CompactCenterTabButton(
                            label = "PADS",
                            accent = TempoDecksColors.SuccessAccent,
                            active = compactTab == CenterCompactTab.PADS,
                            onClick = { compactTab = CenterCompactTab.PADS },
                            modifier = Modifier.testTag("center_tab_pads").weight(1f)
                        )
                        CompactCenterTabButton(
                            label = if (state.autoFadeActive) "FADE●" else "FADE",
                            accent = TempoDecksColors.DeckAAccent,
                            active = compactTab == CenterCompactTab.FADE,
                            onClick = { compactTab = CenterCompactTab.FADE },
                            modifier = Modifier.testTag("center_tab_fade").weight(1f)
                        )
                        CompactCenterTabButton(
                            label = "MIX",
                            accent = TempoDecksColors.DeckBAccent,
                            active = compactTab == CenterCompactTab.MIX,
                            onClick = { compactTab = CenterCompactTab.MIX },
                            modifier = Modifier.testTag("center_tab_mix").weight(1f)
                        )
                        CompactCenterTabButton(
                            label = "EQ",
                            accent = TempoDecksColors.TextPrimary,
                            active = compactTab == CenterCompactTab.EQ,
                            onClick = { compactTab = CenterCompactTab.EQ },
                            modifier = Modifier.testTag("center_tab_eq").weight(1f)
                        )
                    }
                    if (compactTab == CenterCompactTab.EQ) {
                        TempoActionButton(
                            label = "0dB",
                            accent = TempoDecksColors.TextMuted,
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
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    CenterCompactTab.MIX -> {
                        MixerChannelFadersRow(
                            state = state,
                            telemetry = telemetry,
                            onDeckAVolumeChange = onDeckAVolumeChange,
                            onMasterVolumeChange = onMasterVolumeChange,
                            onDeckBVolumeChange = onDeckBVolumeChange,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    CenterCompactTab.EQ -> {
                        MixerEqMatrix(
                            deckAEq = state.deckAEq,
                            deckBEq = state.deckBEq,
                            compact = true,
                            onDeckGainChange = onDeckGainChange,
                            onDeckEqChange = onDeckEqChange,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }

                // Always-visible Crossfader + Direct 1-tap A->B and B->A triggers (zero menu path!)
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
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(if (active) accent.copy(alpha = 0.24f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (active) accent else Color.Transparent,
                shape = RoundedCornerShape(TempoDecksRadii.Xs)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) accent else TempoDecksColors.TextMuted,
            fontSize = metrics.microFontSp.sp,
            fontWeight = if (active) FontWeight.Black else FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Authentic BPM Studio Pro CROSSFADE module hosted directly below SAMPLE PLAYER:
 * - Header + 5 real JUCE fade curves (LIN / PWR / SMT / CUT / S-C)
 * - Recessed LCD displaying fade duration + real mathematical curve preview + live playhead
 * - FADE TIME slider (1..30 s)
 * - MANUAL FADE horizontal crossfader (A..B with instant jumpless manual takeover)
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
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val btnH = if (dense) 20.dp else 23.dp
    val sliderH = if (dense) 14.dp else 18.dp

    Column(
        modifier = modifier
            .testTag("central_crossfade_panel")
            .fillMaxWidth()
            .clip(RoundedCornerShape(TempoDecksRadii.Md))
            .background(TempoDecksColors.PanelElevated.copy(alpha = 0.72f))
            .border(
                width = 1.dp,
                color = if (state.autoFadeActive) TempoDecksColors.SuccessAccent.copy(alpha = 0.65f) else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Md)
            )
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (dense) 3.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 3.dp)
    ) {
        // Header + 5 Curves Rail
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "CROSSFADE",
                color = TempoDecksColors.TextPrimary,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
            Text(
                text = String.format(Locale.US, "%.1fs", state.fadeDurationSeconds),
                color = TempoDecksColors.DeckAAccent,
                fontFamily = FontFamily.Monospace,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }

        // All 5 Real JUCE Auto Fade Curves (1-tap selection)
        TempoSegmentedRail(modifier = Modifier.testTag("crossfade_curves_rail").fillMaxWidth()) {
            AutoFadeCurve.values().forEach { curve ->
                val selected = state.fadeCurve == curve
                Box(
                    modifier = Modifier
                        .testTag("fade_curve_${curve.name.lowercase(Locale.ROOT)}")
                        .weight(1f)
                        .height(if (dense) 17.dp else 20.dp)
                        .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                        .background(if (selected) TempoDecksColors.DeckBAccent.copy(alpha = 0.25f) else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (selected) TempoDecksColors.DeckBAccent else Color.Transparent,
                            shape = RoundedCornerShape(TempoDecksRadii.Xs)
                        )
                        .clickable { onFadeCurveChange(curve) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = curve.shortLabel,
                        color = if (selected) TempoDecksColors.DeckBAccent else TempoDecksColors.TextMuted,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Recessed Crossfade LCD: Curve Plot + Live Gains / Duration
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

        // FADE TIME Slider (1..30 s)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "TIME",
                color = TempoDecksColors.TextSubtle,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            TempoHorizontalSlider(
                valueProvider = { state.fadeDurationSeconds },
                valueRange = DjConsoleMath.MIN_AUTO_FADE_SECONDS..DjConsoleMath.MAX_AUTO_FADE_SECONDS,
                accent = TempoDecksColors.DeckAAccent,
                resetValue = DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS,
                onValueChange = { onFadeDurationChange(it.roundToInt().toFloat()) },
                modifier = Modifier
                    .testTag("fade_time_slider")
                    .weight(1f)
                    .height(sliderH)
            )
            Text(
                text = "${state.fadeDurationSeconds.roundToInt()}s",
                color = TempoDecksColors.DeckAAccent,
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

            // MANUAL FADE Slider (A .. B)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "A",
                    color = TempoDecksColors.DeckAAccent,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
                TempoHorizontalSlider(
                    valueProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                    valueRange = 0f..1f,
                    accent = TempoDecksColors.DeckAAccent,
                    secondaryAccent = TempoDecksColors.DeckBAccent,
                    centerMark = 0.5f,
                    resetValue = 0.5f,
                    onValueChange = onCrossfaderChange,
                    modifier = Modifier
                        .testTag("manual_crossfader")
                        .weight(1f)
                        .height(sliderH + 2.dp)
                )
                Text(
                    text = "B",
                    color = TempoDecksColors.DeckBAccent,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
            }

            // Direct 1-Tap Auto Fade Row: [ A -> B ] [ W* ] [ B -> A ] (or [ STOP ] when active)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TempoActionButton(
                    label = "A → B",
                    accent = TempoDecksColors.DeckAAccent,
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
                        accent = TempoDecksColors.DangerAccent,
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
                    // Authentic BPM Studio Pro 'W' (Wait) key — strictly disabled (no Wait DSP in JUCE)
                    Box(
                        modifier = Modifier
                            .testTag("autofade_wait_disabled")
                            .width(24.dp)
                            .height(btnH)
                            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                            .background(TempoDecksColors.ControlDisabledBg)
                            .border(1.dp, TempoDecksColors.ControlDisabledBorder, RoundedCornerShape(TempoDecksRadii.Xs)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "W",
                            color = TempoDecksColors.TextDisabled,
                            fontSize = metrics.microFontSp.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                TempoActionButton(
                    label = "B → A",
                    accent = TempoDecksColors.DeckBAccent,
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
 * Always-visible Crossfade dock for compact phone mode & MIX/EQ utility views.
 * Exposes MANUAL FADE + both 1-tap A -> B and B -> A buttons directly without any menu.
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
            .clip(RoundedCornerShape(TempoDecksRadii.Md))
            .background(TempoDecksColors.PanelElevated)
            .border(
                width = 1.dp,
                color = if (state.autoFadeActive) TempoDecksColors.SuccessAccent.copy(alpha = 0.65f) else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Md)
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (state.autoFadeActive) {
            AutoFadeProgressBar(telemetry = telemetry)
        }

        if (compact) {
            // Single ergonomic row on Z2453: [A->B]  A[---]B  [B->A] (+ STOP when fading)
            // Keeps direct 1-tap bidirectional Auto Fade + manual crossfader while preserving 3x3 pad height.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                TempoActionButton(
                    label = "A→B",
                    accent = TempoDecksColors.DeckAAccent,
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
                        accent = TempoDecksColors.DangerAccent,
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
                    accent = TempoDecksColors.DeckAAccent,
                    secondaryAccent = TempoDecksColors.DeckBAccent,
                    centerMark = 0.5f,
                    resetValue = 0.5f,
                    onValueChange = onCrossfaderChange,
                    modifier = Modifier
                        .testTag("manual_crossfader")
                        .weight(1f)
                        .height(btnH)
                )
                TempoActionButton(
                    label = "B→A",
                    accent = TempoDecksColors.DeckBAccent,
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
                    accent = TempoDecksColors.DeckAAccent,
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
                        accent = TempoDecksColors.DangerAccent,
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
                        color = TempoDecksColors.TextSubtle,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                TempoActionButton(
                    label = "B → A",
                    accent = TempoDecksColors.DeckBAccent,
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
                    color = TempoDecksColors.DeckAAccent,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
                TempoHorizontalSlider(
                    valueProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                    valueRange = 0f..1f,
                    accent = TempoDecksColors.DeckAAccent,
                    secondaryAccent = TempoDecksColors.DeckBAccent,
                    centerMark = 0.5f,
                    resetValue = 0.5f,
                    onValueChange = onCrossfaderChange,
                    modifier = Modifier
                        .testTag("manual_crossfader")
                        .weight(1f)
                        .height(metrics.sliderHeightDp.dp)
                )
                Text(
                    text = "B",
                    color = TempoDecksColors.DeckBAccent,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun MixerChannelFadersRow(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    onDeckAVolumeChange: (Float) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onDeckBVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChannelStrip(
            label = "CH A",
            value = state.deckAVolume,
            levelProvider = { telemetry.deckALevel },
            accent = TempoDecksColors.DeckAAccent,
            onValueChange = onDeckAVolumeChange,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        ChannelStrip(
            label = "MST",
            value = state.masterVolume,
            levelProvider = { telemetry.masterLevel },
            accent = TempoDecksColors.TextPrimary,
            onValueChange = onMasterVolumeChange,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
        ChannelStrip(
            label = "CH B",
            value = state.deckBVolume,
            levelProvider = { telemetry.deckBLevel },
            accent = TempoDecksColors.DeckBAccent,
            onValueChange = onDeckBVolumeChange,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
    }
}

@Composable
private fun AutoFadePercentReadout(telemetry: StudioTelemetryState) {
    val metrics = LocalConsoleMetrics.current
    Text(
        text = "${(telemetry.autoFadeProgress * 100f).roundToInt()}%",
        color = TempoDecksColors.SuccessAccent,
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
            .background(TempoDecksColors.TrackRailBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(telemetry.autoFadeProgress.coerceIn(0f, 1f))
                .background(TempoDecksColors.SuccessAccent)
        )
    }
}

@Composable
private fun AutoFadeGainReadout(telemetry: StudioTelemetryState) {
    val metrics = LocalConsoleMetrics.current
    Text(
        text = "A:${(telemetry.appliedFadeGainA * 100f).roundToInt()}% B:${(telemetry.appliedFadeGainB * 100f).roundToInt()}%",
        color = TempoDecksColors.TextSecondary,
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
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(TempoDecksColors.LcdBg)
            .border(1.dp, TempoDecksColors.LcdBorder, RoundedCornerShape(TempoDecksRadii.Sm))
    ) {
        val pad = 4.dp.toPx()
        val w = (size.width - pad * 2f).coerceAtLeast(1f)
        val h = (size.height - pad * 2f).coerceAtLeast(1f)
        val steps = 40

        drawLine(
            color = TempoDecksColors.PanelElevated,
            start = Offset(pad + w * 0.5f, pad),
            end = Offset(pad + w * 0.5f, pad + h),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = TempoDecksColors.PanelElevated,
            start = Offset(pad, pad + h * 0.5f),
            end = Offset(pad + w, pad + h * 0.5f),
            strokeWidth = 1.dp.toPx()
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
        drawPath(pathA, color = TempoDecksColors.DeckAAccent, style = Stroke(width = 1.8.dp.toPx()))
        drawPath(pathB, color = TempoDecksColors.DeckBAccent, style = Stroke(width = 1.8.dp.toPx()))

        val cx = pad + crossfaderProvider().coerceIn(0f, 1f) * w
        drawLine(
            color = TempoDecksColors.TextPrimary.copy(alpha = 0.88f),
            start = Offset(cx, pad),
            end = Offset(cx, pad + h),
            strokeWidth = 1.3.dp.toPx()
        )
        drawCircle(
            color = TempoDecksColors.TextPrimary,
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
            accent = TempoDecksColors.DeckAAccent,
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
            accent = TempoDecksColors.DeckBAccent,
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
            color = if (modified) accent else TempoDecksColors.TextMuted,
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
            color = if (modified) TempoDecksColors.TextPrimary else TempoDecksColors.TextSubtle,
            fontFamily = FontFamily.Monospace,
            fontSize = metrics.microFontSp.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(if (compact) 28.dp else 34.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun ChannelStrip(
    label: String,
    value: Float,
    levelProvider: () -> Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TempoVerticalFader(
                value = value,
                accent = accent,
                onValueChange = onValueChange,
                modifier = Modifier
                    .width(metrics.faderWidthDp.dp)
                    .fillMaxHeight()
            )
            TempoVuMeter(
                levelProvider = levelProvider,
                modifier = Modifier
                    .width(metrics.vuMeterWidthDp.dp)
                    .fillMaxHeight()
            )
        }
        Text(
            text = "${(value * 100).roundToInt()}%",
            color = TempoDecksColors.TextSubtle,
            fontFamily = FontFamily.Monospace,
            fontSize = metrics.microFontSp.sp,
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
