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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val DeckAAccent = Color(0xFFFFC247)
internal val DeckBAccent = Color(0xFF42D6C5)
internal val ConsoleBg = Color(0xFF0D1117)
internal val PanelSurface = Color(0xFF161C24)
internal val PanelElevated = Color(0xFF1E2631)
internal val PanelBorder = Color(0xFF2D3846)
internal val DangerAccent = Color(0xFFFF6B6B)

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
    val autoFadeActive: Boolean = false,
    val deckALevel: Float = 0f,
    val deckBLevel: Float = 0f,
    val masterLevel: Float = 0f,
    val deckAEq: DeckEqState = DeckEqState(),
    val deckBEq: DeckEqState = DeckEqState()
)

@Composable
internal fun MixerPanel(
    state: MixerConsoleState,
    compact: Boolean,
    onDeckAVolumeChange: (Float) -> Unit,
    onDeckBVolumeChange: (Float) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onCrossfaderChange: (Float) -> Unit,
    onAutoFadeTo: (Float) -> Unit,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showEqInCompact by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelSurface)
            .border(1.dp, PanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 5.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        // Mixer Header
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
                letterSpacing = 0.8.sp
            )
            if (compact) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    MiniPillButton(
                        label = "FADERS",
                        active = !showEqInCompact,
                        accent = DeckAAccent,
                        onClick = { showEqInCompact = false }
                    )
                    MiniPillButton(
                        label = "EQ·GAIN",
                        active = showEqInCompact,
                        accent = DeckBAccent,
                        onClick = { showEqInCompact = true }
                    )
                    if (showEqInCompact) {
                        MiniPillButton(
                            label = "0dB",
                            active = false,
                            accent = Color(0xFFB0BEC5),
                            onClick = onResetEq
                        )
                    }
                }
            } else {
                MiniPillButton(
                    label = "RESET EQ",
                    active = false,
                    accent = Color(0xFFB0BEC5),
                    onClick = onResetEq
                )
            }
        }

        // Main center area: Faders + VU Meters (and EQ on tablet or via tab on compact phones)
        if (compact && showEqInCompact) {
            MixerEqMatrix(
                deckAEq = state.deckAEq,
                deckBEq = state.deckBEq,
                compact = true,
                onDeckGainChange = onDeckGainChange,
                onDeckEqChange = onDeckEqChange,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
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

        // Crossfader + Manual / Auto Fade
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(PanelElevated)
                .border(1.dp, PanelBorder, RoundedCornerShape(7.dp))
                .padding(horizontal = 6.dp, vertical = if (compact) 3.dp else 5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniPillButton(
                    label = "◀ AUTO A",
                    active = state.autoFadeActive && state.crossfader > 0.01f,
                    accent = DeckAAccent,
                    onClick = { onAutoFadeTo(0f) }
                )
                Text(
                    if (state.autoFadeActive) "FADING…" else "X-FADE",
                    color = if (state.autoFadeActive) DeckAAccent else Color(0xFF8FA0B2),
                    fontSize = if (compact) 7.sp else 9.sp,
                    fontWeight = FontWeight.Bold
                )
                MiniPillButton(
                    label = "AUTO B ▶",
                    active = state.autoFadeActive && state.crossfader < 0.99f,
                    accent = DeckBAccent,
                    onClick = { onAutoFadeTo(1f) }
                )
            }
            DjHorizontalSlider(
                value = state.crossfader,
                valueRange = 0f..1f,
                accent = DeckAAccent,
                secondaryAccent = DeckBAccent,
                centerMark = 0.5f,
                resetValue = 0.5f,
                onValueChange = onCrossfaderChange,
                modifier = Modifier.fillMaxWidth().height(if (compact) 20.dp else 26.dp)
            )
        }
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

        // Tick marks
        for (i in 0..4) {
            val ty = padY + usableH * (i / 4f)
            drawLine(Color(0xFF334152), Offset(cx - 10.dp.toPx(), ty), Offset(cx - 5.dp.toPx(), ty), 1.dp.toPx())
            drawLine(Color(0xFF334152), Offset(cx + 5.dp.toPx(), ty), Offset(cx + 10.dp.toPx(), ty), 1.dp.toPx())
        }

        // Rail slot
        drawRoundRect(
            color = Color(0xFF0A0D12),
            topLeft = Offset(cx - trackW / 2f, padY),
            size = Size(trackW, usableH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )

        val thumbY = padY + (1f - clamped) * usableH
        // Active fill
        drawRoundRect(
            color = accent.copy(alpha = 0.78f),
            topLeft = Offset(cx - trackW / 2f, thumbY),
            size = Size(trackW, (padY + usableH - thumbY).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(3.dp.toPx())
        )

        // Tactile DJ fader cap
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

        // Rail background
        drawRoundRect(
            color = Color(0xFF0A0D12),
            topLeft = Offset(padX, cy - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(2.dp.toPx())
        )

        val thumbX = padX + fraction * usableW

        // Optional center notch (for crossfader / EQ 0 dB)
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

        // Optional Cue point marker on Deck Seek Bar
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

        // Handle cap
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
