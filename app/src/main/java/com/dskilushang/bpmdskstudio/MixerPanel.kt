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
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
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

private enum class MixerViewTab { FADERS, EQ, AUTO }

@Composable
internal fun MixerPanel(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    compact: Boolean,
    onDeckAVolumeChange: (Float) -> Unit,
    onDeckBVolumeChange: (Float) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onCrossfaderChange: (Float) -> Unit,
    onFadeCurveChange: (AutoFadeCurve) -> Unit,
    onFadeDirectionChange: (AutoFadeDirection) -> Unit,
    onFadeDurationChange: (Float) -> Unit,
    onStartAutoFade: () -> Unit,
    onCancelAutoFade: () -> Unit,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val showInlineEq = metrics.showInlineMixerEq
    var activeTab by remember { mutableStateOf(MixerViewTab.FADERS) }

    Column(
        modifier = modifier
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
                    horizontal = if (compact) TempoDecksSpacing.Sm else metrics.panelPaddingHorizontalDp.dp,
                    vertical = (metrics.panelPaddingVerticalDp - 1f).coerceAtLeast(3f).dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else TempoDecksSpacing.Sm)
        ) {
            // Mixer Header + Segmented Mode Rail
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MIXER",
                    color = TempoDecksColors.TextPrimary,
                    fontSize = metrics.labelFontSp.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp,
                    maxLines = 1
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TempoSegmentedRail {
                        if (!showInlineEq) {
                            TempoActionButton(
                                label = "FAD",
                                accent = TempoDecksColors.DeckAAccent,
                                style = TempoButtonStyle.PILL,
                                active = activeTab == MixerViewTab.FADERS,
                                height = if (compact) 20.dp else 24.dp,
                                horizontalPadding = if (compact) 5.dp else 7.dp,
                                onClick = { activeTab = MixerViewTab.FADERS }
                            )
                            TempoActionButton(
                                label = "EQ",
                                accent = TempoDecksColors.DeckBAccent,
                                style = TempoButtonStyle.PILL,
                                active = activeTab == MixerViewTab.EQ,
                                height = if (compact) 20.dp else 24.dp,
                                horizontalPadding = if (compact) 5.dp else 7.dp,
                                onClick = { activeTab = MixerViewTab.EQ }
                            )
                            TempoActionButton(
                                label = if (state.autoFadeActive) "AUTO●" else "AUTO",
                                accent = if (state.autoFadeActive) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckAAccent,
                                style = TempoButtonStyle.PILL,
                                active = activeTab == MixerViewTab.AUTO || state.autoFadeActive,
                                height = if (compact) 20.dp else 24.dp,
                                horizontalPadding = if (compact) 5.dp else 7.dp,
                                onClick = { activeTab = MixerViewTab.AUTO }
                            )
                        } else {
                            TempoActionButton(
                                label = "MIX+EQ",
                                accent = TempoDecksColors.DeckAAccent,
                                style = TempoButtonStyle.PILL,
                                active = activeTab != MixerViewTab.AUTO,
                                height = 24.dp,
                                onClick = { activeTab = MixerViewTab.FADERS }
                            )
                            TempoActionButton(
                                label = if (state.autoFadeActive) "AUTO ●" else "AUTO FADE",
                                accent = if (state.autoFadeActive) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckBAccent,
                                style = TempoButtonStyle.PILL,
                                active = activeTab == MixerViewTab.AUTO || state.autoFadeActive,
                                height = 24.dp,
                                onClick = { activeTab = MixerViewTab.AUTO }
                            )
                        }
                    }

                    if ((showInlineEq && activeTab != MixerViewTab.AUTO) || (!showInlineEq && activeTab == MixerViewTab.EQ)) {
                        TempoActionButton(
                            label = "0dB",
                            accent = TempoDecksColors.TextMuted,
                            style = TempoButtonStyle.PILL,
                            height = if (compact) 20.dp else 24.dp,
                            horizontalPadding = 5.dp,
                            onClick = onResetEq
                        )
                    }
                }
            }

            // Main Center Area
            when {
                activeTab == MixerViewTab.AUTO -> {
                    AutoFadeControlPanel(
                        state = state,
                        telemetry = telemetry,
                        compact = compact,
                        onFadeCurveChange = onFadeCurveChange,
                        onFadeDirectionChange = onFadeDirectionChange,
                        onFadeDurationChange = onFadeDurationChange,
                        onStartAutoFade = onStartAutoFade,
                        onCancelAutoFade = onCancelAutoFade,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
                !showInlineEq && activeTab == MixerViewTab.EQ -> {
                    MixerEqMatrix(
                        deckAEq = state.deckAEq,
                        deckBEq = state.deckBEq,
                        compact = compact,
                        onDeckGainChange = onDeckGainChange,
                        onDeckEqChange = onDeckEqChange,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
                else -> {
                    if (showInlineEq) {
                        MixerEqMatrix(
                            deckAEq = state.deckAEq,
                            deckBEq = state.deckBEq,
                            compact = false,
                            onDeckGainChange = onDeckGainChange,
                            onDeckEqChange = onDeckEqChange,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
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
            }

            // Always-Visible Crossfader Dock + Quick Transition Control + Live Progress Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(TempoDecksRadii.Md))
                    .background(TempoDecksColors.PanelElevated)
                    .border(
                        width = 1.dp,
                        color = if (state.autoFadeActive) TempoDecksColors.SuccessAccent.copy(alpha = 0.65f) else TempoDecksColors.PanelBorder,
                        shape = RoundedCornerShape(TempoDecksRadii.Md)
                    )
                    .padding(horizontal = TempoDecksSpacing.Sm, vertical = if (compact) 3.dp else 5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${state.fadeCurve.shortLabel} · ${state.fadeDurationSeconds.roundToInt()}s",
                        color = TempoDecksColors.TextSubtle,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.autoFadeActive) {
                            AutoFadePercentReadout(telemetry = telemetry)
                            TempoActionButton(
                                label = "STOP",
                                accent = TempoDecksColors.DangerAccent,
                                style = TempoButtonStyle.PILL,
                                active = true,
                                height = if (compact) 19.dp else 22.dp,
                                horizontalPadding = 6.dp,
                                onClick = onCancelAutoFade
                            )
                        } else {
                            TempoActionButton(
                                label = state.fadeDirection.label,
                                accent = TempoDecksColors.SuccessAccent,
                                style = TempoButtonStyle.PILL,
                                icon = TempoDecksIcons.SwapHoriz,
                                iconSize = 10.dp,
                                height = if (compact) 19.dp else 22.dp,
                                horizontalPadding = 6.dp,
                                onClick = onStartAutoFade
                            )
                        }
                    }
                }

                if (state.autoFadeActive) {
                    AutoFadeProgressBar(telemetry = telemetry)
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
                            .weight(1f)
                            .height(if (compact) 20.dp else metrics.sliderHeightDp.dp)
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
private fun AutoFadeControlPanel(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    compact: Boolean,
    onFadeCurveChange: (AutoFadeCurve) -> Unit,
    onFadeDirectionChange: (AutoFadeDirection) -> Unit,
    onFadeDurationChange: (Float) -> Unit,
    onStartAutoFade: () -> Unit,
    onCancelAutoFade: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else TempoDecksSpacing.Sm)
    ) {
        // Direction Switcher + Live DSP Gains Readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TempoSegmentedRail {
                TempoActionButton(
                    label = AutoFadeDirection.A_TO_B.label,
                    accent = TempoDecksColors.DeckAAccent,
                    style = TempoButtonStyle.PILL,
                    active = state.fadeDirection == AutoFadeDirection.A_TO_B,
                    height = if (compact) 19.dp else 24.dp,
                    horizontalPadding = if (compact) 5.dp else 8.dp,
                    onClick = { onFadeDirectionChange(AutoFadeDirection.A_TO_B) }
                )
                TempoActionButton(
                    label = AutoFadeDirection.B_TO_A.label,
                    accent = TempoDecksColors.DeckBAccent,
                    style = TempoButtonStyle.PILL,
                    active = state.fadeDirection == AutoFadeDirection.B_TO_A,
                    height = if (compact) 19.dp else 24.dp,
                    horizontalPadding = if (compact) 5.dp else 8.dp,
                    onClick = { onFadeDirectionChange(AutoFadeDirection.B_TO_A) }
                )
            }
            AutoFadeGainReadout(telemetry = telemetry)
        }

        // 5 Fade Curves Selector (LIN / PWR / EXP / LOG / S-CRV)
        TempoSegmentedRail(modifier = Modifier.fillMaxWidth()) {
            AutoFadeCurve.values().forEach { curve ->
                val selected = state.fadeCurve == curve
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (compact) 19.dp else 24.dp)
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

        // Live Mathematical Curve Preview Canvas (real gainA / gainB envelopes + playhead)
        FadeCurvePreviewCanvas(
            curve = state.fadeCurve,
            crossfaderProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )

        // Duration Selector (1–30s, default 8s)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
        ) {
            Text(
                text = "DUR",
                color = TempoDecksColors.TextSubtle,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Bold
            )
            TempoHorizontalSlider(
                valueProvider = { state.fadeDurationSeconds },
                valueRange = DjConsoleMath.MIN_AUTO_FADE_SECONDS..DjConsoleMath.MAX_AUTO_FADE_SECONDS,
                accent = TempoDecksColors.DeckAAccent,
                resetValue = DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS,
                onValueChange = { onFadeDurationChange(it.roundToInt().toFloat()) },
                modifier = Modifier.weight(1f).height(if (compact) 18.dp else 22.dp)
            )
            Text(
                text = "${state.fadeDurationSeconds.roundToInt()}s",
                color = TempoDecksColors.DeckAAccent,
                fontFamily = FontFamily.Monospace,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.width(if (compact) 26.dp else 30.dp),
                textAlign = TextAlign.End
            )
        }

        // Dedicated START & CANCEL buttons on large phones / tablets (on compact 640x360,
        // the Crossfader dock immediately below hosts the primary trigger so the curve preview stays generous)
        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
            ) {
                TempoActionButton(
                    label = if (state.autoFadeActive) "RESTART" else "START FADE",
                    accent = TempoDecksColors.SuccessAccent,
                    style = TempoButtonStyle.PRIMARY,
                    icon = TempoDecksIcons.Play,
                    active = state.autoFadeActive,
                    height = 30.dp,
                    onClick = onStartAutoFade,
                    modifier = Modifier.weight(1f)
                )
                TempoActionButton(
                    label = "CANCEL",
                    accent = TempoDecksColors.DangerAccent,
                    style = TempoButtonStyle.SECONDARY,
                    icon = TempoDecksIcons.Stop,
                    active = state.autoFadeActive,
                    enabled = state.autoFadeActive,
                    height = 30.dp,
                    onClick = onCancelAutoFade,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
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
        val pad = 5.dp.toPx()
        val w = (size.width - pad * 2f).coerceAtLeast(1f)
        val h = (size.height - pad * 2f).coerceAtLeast(1f)
        val steps = 40

        // Subtle center vertical & horizontal reference lines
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

        // Live crossfader playhead line + top marker dot (draw-phase read only)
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
