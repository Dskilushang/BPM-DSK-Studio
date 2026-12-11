package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal val DeckAAccent = Color(0xFFFFC247)
internal val DeckBAccent = Color(0xFF42D6C5)
internal val ConsoleBg = Color(0xFF0D1117)
internal val PanelSurface = Color(0xFF161C24)
internal val PanelElevated = Color(0xFF1E2631)
internal val PanelBorder = Color(0xFF2D3846)
internal val DangerAccent = Color(0xFFFF6B6B)
internal val SuccessAccent = Color(0xFF2ECC71)

internal data class DeckEqState(
    val gainDb: Float = 0f,
    val highDb: Float = 0f,
    val midDb: Float = 0f,
    val lowDb: Float = 0f
)

internal data class MixerConsoleState(
    val deckAVolume: Float = 0.85f,
    val deckBVolume: Float = 0.85f,
    val masterVolume: Float = 0.85f,
    val crossfader: Float = 0.5f,
    val fadeCurve: AutoFadeCurve = AutoFadeCurve.CONSTANT_POWER,
    val fadeDirection: AutoFadeDirection = AutoFadeDirection.A_TO_B,
    val fadeDurationSeconds: Float = DjConsoleMath.DEFAULT_AUTO_FADE_SECONDS,
    val autoFadeActive: Boolean = false,
    val autoFadeProgress: Float = 0f,
    val appliedFadeGainA: Float = 0.7071f,
    val appliedFadeGainB: Float = 0.7071f,
    val deckALevel: Float = 0f,
    val deckBLevel: Float = 0f,
    val masterLevel: Float = 0f,
    val deckAEq: DeckEqState = DeckEqState(),
    val deckBEq: DeckEqState = DeckEqState()
)

private enum class MixerViewTab { FADERS, EQ, AUTO }

@Composable
internal fun MixerPanel(
    state: MixerConsoleState,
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
                        level = state.deckALevel,
                        accent = DeckAAccent,
                        compact = compact,
                        onValueChange = onDeckAVolumeChange,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ChannelStrip(
                        label = "MST",
                        value = state.masterVolume,
                        level = state.masterLevel,
                        accent = Color.White,
                        compact = compact,
                        onValueChange = onMasterVolumeChange,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    ChannelStrip(
                        label = "CH B",
                        value = state.deckBVolume,
                        level = state.deckBLevel,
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
                        Text(
                            "${(state.autoFadeProgress * 100f).roundToInt()}%",
                            color = SuccessAccent,
                            fontSize = if (compact) 7.sp else 8.sp,
                            fontWeight = FontWeight.Black
                        )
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
                            .fillMaxWidth(state.autoFadeProgress.coerceIn(0f, 1f))
                            .background(SuccessAccent)
                    )
                }
            }
            DjHorizontalSlider(
                value = state.crossfader,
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
private fun AutoFadeControlPanel(
    state: MixerConsoleState,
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
            Text(
                "A:${(state.appliedFadeGainA * 100f).roundToInt()}% B:${(state.appliedFadeGainB * 100f).roundToInt()}%",
                color = Color(0xFFD5E1EC),
                fontSize = if (compact) 7.sp else 9.sp,
                fontWeight = FontWeight.Bold
            )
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
            crossfader = state.crossfader,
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
    crossfader: Float,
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

        // Current crossfader playhead line
        val cx = pad + crossfader.coerceIn(0f, 1f) * w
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
    level: Float,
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
            DjVerticalFader(
                value = value,
                accent = accent,
                onValueChange = onValueChange,
                modifier = Modifier.width(if (compact) 26.dp else 34.dp).fillMaxHeight()
            )
            DjVuMeter(
                level = level,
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
    val latestOnChange by rememberUpdatedState(onValueChange)
    val clamped = value.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { latestOnChange(resetValue) },
                    onTap = { offset ->
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val v = (1f - offset.y / h).coerceIn(0f, 1f)
                        latestOnChange(v)
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val v = (1f - change.position.y / h).coerceIn(0f, 1f)
                    latestOnChange(v)
                }
            }
    ) {
        val trackW = 5.dp.toPx()
        val padY = 8.dp.toPx()
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
        val cx = size.width / 2f

        for (i in 0..4) {
            val ty = padY + usableH * (i / 4f)
            drawLine(Color(0xFF334152), Offset(cx - 10.dp.toPx(), ty), Offset(cx - 5.dp.toPx(), ty), 1.dp.toPx())
            drawLine(Color(0xFF334152), Offset(cx + 5.dp.toPx(), ty), Offset(cx + 10.dp.toPx(), ty), 1.dp.toPx())
        }

        drawRoundRect(
            color = Color(0xFF0A0D12),
            topLeft = Offset(cx - trackW / 2f, padY),
            size = Size(trackW, usableH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )

        val thumbY = padY + (1f - clamped) * usableH
        drawRoundRect(
            color = accent.copy(alpha = 0.78f),
            topLeft = Offset(cx - trackW / 2f, thumbY),
            size = Size(trackW, (padY + usableH - thumbY).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(3.dp.toPx())
        )

        val capW = (size.width * 0.86f).coerceAtLeast(16.dp.toPx())
        val capH = 12.dp.toPx()
        drawRoundRect(
            color = Color(0xFF2B3544),
            topLeft = Offset(cx - capW / 2f, thumbY - capH / 2f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )
        drawLine(
            color = accent,
            start = Offset(cx - capW / 2f + 2.dp.toPx(), thumbY),
            end = Offset(cx + capW / 2f - 2.dp.toPx(), thumbY),
            strokeWidth = 2.dp.toPx()
        )
    }
}

@Composable
internal fun DjVuMeter(
    level: Float,
    modifier: Modifier = Modifier
) {
    val clamped = level.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val segments = 12
        val gap = 1.5.dp.toPx()
        val segH = ((size.height - gap * (segments - 1)) / segments).coerceAtLeast(1.5.dp.toPx())
        val litCount = (clamped * segments + 0.35f).toInt().coerceIn(0, segments)

        for (i in 0 until segments) {
            val fromBottom = i
            val y = size.height - (fromBottom + 1) * segH - fromBottom * gap
            val active = fromBottom < litCount
            val segColor = when {
                fromBottom >= 10 -> Color(0xFFFF5252)
                fromBottom >= 7 -> Color(0xFFFFC247)
                else -> Color(0xFF2ECC71)
            }
            drawRoundRect(
                color = if (active) segColor else Color(0xFF1D2632),
                topLeft = Offset(0f, y),
                size = Size(size.width, segH),
                cornerRadius = CornerRadius(1.5.dp.toPx())
            )
        }
    }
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
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestRange by rememberUpdatedState(valueRange)
    val latestEnabled by rememberUpdatedState(enabled)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (latestEnabled && resetValue != null) {
                            latestOnChange(resetValue.coerceIn(latestRange.start, latestRange.endInclusive))
                        }
                    },
                    onTap = { offset ->
                        if (!latestEnabled) return@detectTapGestures
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val frac = (offset.x / w).coerceIn(0f, 1f)
                        val target = latestRange.start + frac * (latestRange.endInclusive - latestRange.start)
                        latestOnChange(target)
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    if (!latestEnabled) return@detectDragGestures
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val frac = (change.position.x / w).coerceIn(0f, 1f)
                    val target = latestRange.start + frac * (latestRange.endInclusive - latestRange.start)
                    latestOnChange(target)
                }
            }
    ) {
        val padX = 7.dp.toPx()
        val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
        val cy = size.height / 2f
        val trackH = 4.dp.toPx()

        drawRoundRect(
            color = Color(0xFF0A0D12),
            topLeft = Offset(padX, cy - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(2.dp.toPx())
        )

        val thumbX = padX + fraction * usableW

        if (centerMark != null) {
            val centerFrac = ((centerMark - valueRange.start) / span).coerceIn(0f, 1f)
            val centerX = padX + centerFrac * usableW
            drawLine(
                color = Color(0xFF475769),
                start = Offset(centerX, 2.dp.toPx()),
                end = Offset(centerX, size.height - 2.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            val fillLeft = minOf(centerX, thumbX)
            val fillWidth = kotlin.math.abs(thumbX - centerX)
            val fillColor = if (secondaryAccent != null && thumbX > centerX) secondaryAccent else accent
            drawRoundRect(
                color = fillColor.copy(alpha = if (enabled) 0.8f else 0.3f),
                topLeft = Offset(fillLeft, cy - trackH / 2f),
                size = Size(fillWidth, trackH),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        } else {
            drawRoundRect(
                color = accent.copy(alpha = if (enabled) 0.85f else 0.28f),
                topLeft = Offset(padX, cy - trackH / 2f),
                size = Size((thumbX - padX).coerceAtLeast(0f), trackH),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }

        if (markerValue != null && markerValue > valueRange.start) {
            val markerFrac = ((markerValue - valueRange.start) / span).coerceIn(0f, 1f)
            val mx = padX + markerFrac * usableW
            drawLine(
                color = DangerAccent,
                start = Offset(mx, 1.dp.toPx()),
                end = Offset(mx, size.height - 1.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }

        val capW = 10.dp.toPx()
        val capH = (size.height * 0.78f).coerceIn(10.dp.toPx(), 18.dp.toPx())
        drawRoundRect(
            color = if (enabled) Color(0xFF2F3A4B) else Color(0xFF202731),
            topLeft = Offset(thumbX - capW / 2f, cy - capH / 2f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )
        drawLine(
            color = if (enabled) accent else Color.Gray,
            start = Offset(thumbX, cy - capH / 2f + 2.dp.toPx()),
            end = Offset(thumbX, cy + capH / 2f - 2.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
    }
}

@Composable
internal fun MiniPillButton(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    height: Dp = 18.dp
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
