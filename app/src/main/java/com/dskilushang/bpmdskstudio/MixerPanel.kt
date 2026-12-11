package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.components.TempoVerticalFader
import com.dskilushang.bpmdskstudio.ui.components.TempoVuMeter
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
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
    var activeTab by remember { mutableStateOf(MixerViewTab.FADERS) }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelSurface)
            .border(1.dp, PanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 5.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        // Mixer Header + Mode Tabs
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "MIXER",
                color = Color.White,
                fontSize = if (compact) 9.sp else 11.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (compact) {
                    MiniPillButton("FAD", activeTab == MixerViewTab.FADERS, DeckAAccent, onClick = { activeTab = MixerViewTab.FADERS })
                    MiniPillButton("EQ", activeTab == MixerViewTab.EQ, DeckBAccent, onClick = { activeTab = MixerViewTab.EQ })
                    MiniPillButton(
                        if (state.autoFadeActive) "AUTO●" else "AUTO",
                        activeTab == MixerViewTab.AUTO || state.autoFadeActive,
                        if (state.autoFadeActive) SuccessAccent else DeckAAccent,
                        onClick = { activeTab = MixerViewTab.AUTO }
                    )
                    if (activeTab == MixerViewTab.EQ) {
                        MiniPillButton("0dB", false, Color(0xFFB0BEC5), onClick = onResetEq)
                    }
                } else {
                    MiniPillButton("MIX+EQ", activeTab != MixerViewTab.AUTO, DeckAAccent, onClick = { activeTab = MixerViewTab.FADERS })
                    MiniPillButton(
                        if (state.autoFadeActive) "AUTO FADE ●" else "AUTO FADE",
                        activeTab == MixerViewTab.AUTO || state.autoFadeActive,
                        if (state.autoFadeActive) SuccessAccent else DeckBAccent,
                        onClick = { activeTab = MixerViewTab.AUTO }
                    )
                    if (activeTab != MixerViewTab.AUTO) {
                        MiniPillButton("0dB", false, Color(0xFFB0BEC5), onClick = onResetEq)
                    }
                }
            }
        }

        // Main center area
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
            compact && activeTab == MixerViewTab.EQ -> {
                MixerEqMatrix(
                    deckAEq = state.deckAEq,
                    deckBEq = state.deckBEq,
                    compact = true,
                    onDeckGainChange = onDeckGainChange,
                    onDeckEqChange = onDeckEqChange,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
            else -> {
                if (!compact) {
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
                        accent = DeckAAccent,
                        compact = compact,
                        onValueChange = onDeckAVolumeChange,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ChannelStrip(
                        label = "MST",
                        value = state.masterVolume,
                        levelProvider = { telemetry.masterLevel },
                        accent = Color.White,
                        compact = compact,
                        onValueChange = onMasterVolumeChange,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ChannelStrip(
                        label = "CH B",
                        value = state.deckBVolume,
                        levelProvider = { telemetry.deckBLevel },
                        accent = DeckBAccent,
                        compact = compact,
                        onValueChange = onDeckBVolumeChange,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }

        // Always-visible Crossfader + Quick Transition Controls + Progress Indicator
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(PanelElevated)
                .border(1.dp, if (state.autoFadeActive) SuccessAccent.copy(alpha = 0.6f) else PanelBorder, RoundedCornerShape(7.dp))
                .padding(horizontal = 6.dp, vertical = if (compact) 3.dp else 5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${state.fadeCurve.shortLabel} · ${state.fadeDurationSeconds.roundToInt()}s",
                    color = Color(0xFF9FB0C2),
                    fontSize = if (compact) 7.sp else 8.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.autoFadeActive) {
                        AutoFadePercentReadout(telemetry = telemetry, compact = compact)
                        MiniPillButton("CANCEL", active = true, accent = DangerAccent, height = 16.dp, onClick = onCancelAutoFade)
                    } else {
                        MiniPillButton(
                            "START ${state.fadeDirection.label}",
                            active = false,
                            accent = SuccessAccent,
                            height = 16.dp,
                            onClick = onStartAutoFade
                        )
                    }
                }
            }
            if (state.autoFadeActive) {
                AutoFadeProgressBar(telemetry = telemetry)
            }
            TempoHorizontalSlider(
                valueProvider = { if (state.autoFadeActive) telemetry.crossfaderLive else state.crossfader },
                valueRange = 0f..1f,
                accent = DeckAAccent,
                secondaryAccent = DeckBAccent,
                centerMark = 0.5f,
                resetValue = 0.5f,
                onValueChange = onCrossfaderChange,
                modifier = Modifier.fillMaxWidth().height(if (compact) 18.dp else 24.dp)
            )
        }
    }
}

@Composable
private fun AutoFadePercentReadout(telemetry: StudioTelemetryState, compact: Boolean) {
    Text(
        "${(telemetry.autoFadeProgress * 100f).roundToInt()}%",
        color = SuccessAccent,
        fontSize = if (compact) 7.sp else 8.sp,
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
            .background(Color(0xFF0A0D12))
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(telemetry.autoFadeProgress.coerceIn(0f, 1f))
                .background(SuccessAccent)
        )
    }
}

@Composable
private fun AutoFadeGainReadout(telemetry: StudioTelemetryState, compact: Boolean) {
    Text(
        "A:${(telemetry.appliedFadeGainA * 100f).roundToInt()}% B:${(telemetry.appliedFadeGainB * 100f).roundToInt()}%",
        color = Color(0xFFD5E1EC),
        fontSize = if (compact) 7.sp else 9.sp,
        fontWeight = FontWeight.Bold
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
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
    ) {
        // Direction Row + Live DSP Gains Readout
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                MiniPillButton(
                    label = AutoFadeDirection.A_TO_B.label,
                    active = state.fadeDirection == AutoFadeDirection.A_TO_B,
                    accent = DeckAAccent,
                    height = if (compact) 18.dp else 22.dp,
                    onClick = { onFadeDirectionChange(AutoFadeDirection.A_TO_B) }
                )
                MiniPillButton(
                    label = AutoFadeDirection.B_TO_A.label,
                    active = state.fadeDirection == AutoFadeDirection.B_TO_A,
                    accent = DeckBAccent,
                    height = if (compact) 18.dp else 22.dp,
                    onClick = { onFadeDirectionChange(AutoFadeDirection.B_TO_A) }
                )
            }
            AutoFadeGainReadout(telemetry = telemetry, compact = compact)
        }

        // 5 Fade Curves Selector
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AutoFadeCurve.values().forEach { curve ->
                val selected = state.fadeCurve == curve
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (compact) 18.dp else 22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (selected) DeckBAccent.copy(alpha = 0.25f) else PanelElevated)
                        .border(1.dp, if (selected) DeckBAccent else PanelBorder, RoundedCornerShape(4.dp))
                        .clickable { onFadeCurveChange(curve) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        curve.shortLabel,
                        color = if (selected) DeckBAccent else Color(0xFFB8C5D4),
                        fontSize = if (compact) 6.sp else 8.sp,
                        fontWeight = FontWeight.Black,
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
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                "DUR",
                color = Color(0xFF9FB0C2),
                fontSize = if (compact) 7.sp else 9.sp,
                fontWeight = FontWeight.Bold
            )
            DjHorizontalSlider(
                value = state.fadeDurationSeconds,
                valueRange = DjConsoleMath.MIN_AUTO_FADE_SECONDS..DjConsoleMath.MAX_AUTO_FADE_SECONDS,
                accent = DeckAAccent,
                resetValue = DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS,
                onValueChange = { onFadeDurationChange(it.roundToInt().toFloat()) },
                modifier = Modifier.weight(1f).height(if (compact) 16.dp else 20.dp)
            )
            Text(
                "${state.fadeDurationSeconds.roundToInt()}s",
                color = DeckAAccent,
                fontSize = if (compact) 8.sp else 10.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.width(if (compact) 22.dp else 26.dp),
                textAlign = TextAlign.End
            )
        }

        // START & CANCEL Transition Action Buttons
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (compact) 22.dp else 28.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(SuccessAccent.copy(alpha = 0.22f))
                    .border(1.dp, SuccessAccent, RoundedCornerShape(5.dp))
                    .clickable(onClick = onStartAutoFade),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (state.autoFadeActive) "RESTART" else "START",
                    color = SuccessAccent,
                    fontSize = if (compact) 8.sp else 10.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (compact) 22.dp else 28.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (state.autoFadeActive) DangerAccent.copy(alpha = 0.22f) else PanelElevated)
                    .border(1.dp, if (state.autoFadeActive) DangerAccent else PanelBorder, RoundedCornerShape(5.dp))
                    .clickable(enabled = state.autoFadeActive, onClick = onCancelAutoFade),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "CANCEL",
                    color = if (state.autoFadeActive) DangerAccent else Color(0xFF5A6878),
                    fontSize = if (compact) 8.sp else 10.sp,
                    fontWeight = FontWeight.Black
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
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF0A0E14))
            .border(1.dp, Color(0xFF232D3B), RoundedCornerShape(5.dp))
    ) {
        val pad = 4.dp.toPx()
        val w = (size.width - pad * 2f).coerceAtLeast(1f)
        val h = (size.height - pad * 2f).coerceAtLeast(1f)
        val steps = 40

        // Center grid line
        drawLine(
            color = Color(0xFF1E2936),
            start = Offset(pad + w * 0.5f, pad),
            end = Offset(pad + w * 0.5f, pad + h),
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
        drawPath(pathA, color = DeckAAccent, style = Stroke(width = 1.6.dp.toPx()))
        drawPath(pathB, color = DeckBAccent, style = Stroke(width = 1.6.dp.toPx()))

        // Current crossfader playhead line (draw-phase read only)
        val cx = pad + crossfaderProvider().coerceIn(0f, 1f) * w
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(cx, pad),
            end = Offset(cx, pad + h),
            strokeWidth = 1.2.dp.toPx()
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
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)
    ) {
        DeckEqColumn(
            title = "EQ A",
            eq = deckAEq,
            accent = DeckAAccent,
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
            accent = DeckBAccent,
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
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        Text(
            title,
            color = accent,
            fontSize = if (compact) 7.sp else 9.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
        EqBandRow("GAIN", eq.gainDb, -12f..12f, accent, compact, onGainChange)
        EqBandRow("HI", eq.highDb, -18f..12f, accent, compact, onHighChange)
        EqBandRow("MID", eq.midDb, -18f..12f, accent, compact, onMidChange)
        EqBandRow("LOW", eq.lowDb, -18f..12f, accent, compact, onLowChange)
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
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            label,
            color = Color(0xFFB8C5D4),
            fontSize = if (compact) 7.sp else 8.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(if (compact) 22.dp else 26.dp)
        )
        DjHorizontalSlider(
            value = valueDb,
            valueRange = range,
            accent = accent,
            centerMark = 0f,
            resetValue = 0f,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f).height(if (compact) 14.dp else 18.dp)
        )
        Text(
            DjConsoleMath.formatDb(valueDb),
            color = Color(0xFFD5E1EC),
            fontSize = if (compact) 6.sp else 8.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(if (compact) 22.dp else 28.dp)
        )
    }
}

@Composable
private fun ChannelStrip(
    label: String,
    value: Float,
    levelProvider: () -> Float,
    accent: Color,
    compact: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            label,
            color = accent,
            fontSize = if (compact) 7.sp else 9.sp,
            fontWeight = FontWeight.Black
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TempoVerticalFader(
                value = value,
                accent = accent,
                onValueChange = onValueChange,
                modifier = Modifier.width(if (compact) 26.dp else 34.dp).fillMaxHeight()
            )
            TempoVuMeter(
                levelProvider = levelProvider,
                modifier = Modifier.width(if (compact) 7.dp else 10.dp).fillMaxHeight()
            )
        }
        Text(
            "${(value * 100).toInt()}%",
            color = Color(0xFF9FB0C2),
            fontSize = if (compact) 7.sp else 8.sp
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
    height: Dp = 18.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(height)
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) accent.copy(alpha = 0.24f) else Color(0xFF212B37))
            .border(1.dp, if (active) accent else PanelBorder, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) accent else Color(0xFFB8C5D4),
            fontSize = 7.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
