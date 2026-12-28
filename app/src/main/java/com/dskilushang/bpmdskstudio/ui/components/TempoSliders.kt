package com.dskilushang.bpmdskstudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.SliderTouchMath
import com.dskilushang.bpmdskstudio.ui.theme.VuPeakDecayMath
import kotlin.math.abs

private const val DOUBLE_TAP_WINDOW_MS = 280L

/**
 * Authentic BPM Studio Pro vertical DJ hardware fader:
 * - Recessed dark milled aluminum slot with inner bevel
 * - Precision calibrated silkscreen tick scale on both sides
 * - 3D contoured Silver/Titanium metallic fader cap with center notch
 * - Immediate press-and-drag touch response + double-tap reset to [resetValue]
 */
@Composable
fun TempoVerticalFader(
    value: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    resetValue: Float = 0.85f,
    enabled: Boolean = true,
    centerDetent: Boolean = false,
    detentPosition: Float = 0.5f,
    modifier: Modifier = Modifier
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestReset by rememberUpdatedState(resetValue)
    val latestEnabled by rememberUpdatedState(enabled)
    val clamped = value.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            var lastTapTimeMs = 0L
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!latestEnabled) return@awaitEachGesture
                val padYPx = 8.dp.toPx()
                val now = System.currentTimeMillis()
                val startPos = down.position
                var moved = false

                latestOnChange(
                    SliderTouchMath.verticalPositionToValue(
                        yPx = down.position.y,
                        totalHeightPx = size.height.toFloat(),
                        padYPx = padYPx
                    )
                )

                drag(down.id) { change ->
                    if (abs(change.position.y - startPos.y) > 4f) moved = true
                    change.consume()
                    latestOnChange(
                        SliderTouchMath.verticalPositionToValue(
                            yPx = change.position.y,
                            totalHeightPx = size.height.toFloat(),
                            padYPx = padYPx
                        )
                    )
                }

                if (!moved) {
                    if (now - lastTapTimeMs <= DOUBLE_TAP_WINDOW_MS) {
                        latestOnChange(latestReset.coerceIn(0f, 1f))
                        lastTapTimeMs = 0L
                    } else {
                        lastTapTimeMs = now
                    }
                } else {
                    lastTapTimeMs = 0L
                }
            }
        }
    ) {
        val trackW = 5.dp.toPx()
        val padY = 8.dp.toPx()
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
        val cx = size.width / 2f
        val tickColor = if (enabled) BpmHardwareColors.FaderScaleTick.copy(alpha = 0.65f) else BpmHardwareColors.SilkscreenDisabled.copy(alpha = 0.40f)
        val tickOuter = (size.width * 0.45f).coerceIn(7.dp.toPx(), 12.dp.toPx())
        val tickInner = (trackW / 2f) + 2.dp.toPx()

        // Calibrated silkscreen scale ticks (authentic BPM Studio Pro vertical pitch/channel look)
        val steps = 10
        for (i in 0..steps) {
            val ty = padY + usableH * (i / steps.toFloat())
            val isMajor = i == 0 || i == steps || i == steps / 2
            val stroke = if (isMajor) 1.4.dp.toPx() else 0.85.dp.toPx()
            val lenOuter = if (isMajor) tickOuter else (tickInner + (tickOuter - tickInner) * 0.65f)
            val c = if (centerDetent && i == steps / 2 && enabled) BpmHardwareColors.FaderScaleDetent else tickColor
            drawLine(c, Offset(cx - lenOuter, ty), Offset(cx - tickInner, ty), stroke)
            drawLine(c, Offset(cx + tickInner, ty), Offset(cx + lenOuter, ty), stroke)
        }

        // Custom detent mark (e.g. 0 dB at 0.60 on asymmetric -18..+12 dB EQ faders)
        if (centerDetent && abs(detentPosition - 0.5f) > 0.02f) {
            val dy = padY + (1f - detentPosition.coerceIn(0f, 1f)) * usableH
            val dc = if (enabled) BpmHardwareColors.FaderScaleDetent else tickColor
            drawLine(dc, Offset(cx - tickOuter, dy), Offset(cx - tickInner, dy), 1.6.dp.toPx())
            drawLine(dc, Offset(cx + tickInner, dy), Offset(cx + tickOuter, dy), 1.6.dp.toPx())
        }

        // Milled dark fader groove with subtle metallic lip
        drawRoundRect(
            color = BpmHardwareColors.GrooveBg,
            topLeft = Offset(cx - trackW / 2f, padY),
            size = Size(trackW, usableH),
            cornerRadius = CornerRadius(2.5.dp.toPx())
        )
        drawRoundRect(
            color = BpmHardwareColors.RimSilver.copy(alpha = 0.45f),
            topLeft = Offset(cx - trackW / 2f, padY),
            size = Size(trackW, usableH),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx())
        )

        val thumbY = padY + (1f - clamped) * usableH
        val fillColor = if (enabled) accent.copy(alpha = 0.80f) else BpmHardwareColors.SilkscreenDisabled.copy(alpha = 0.22f)
        if (!centerDetent) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(cx - trackW / 2f + 1f, thumbY),
                size = Size((trackW - 2f).coerceAtLeast(1f), (padY + usableH - thumbY).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        } else {
            val detY = padY + (1f - detentPosition.coerceIn(0f, 1f)) * usableH
            val top = minOf(detY, thumbY)
            val fillH = abs(thumbY - detY)
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(cx - trackW / 2f + 1f, top),
                size = Size((trackW - 2f).coerceAtLeast(1f), fillH),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }

        // 3D Contoured Silver / Titanium Metallic Fader Cap
        val capW = (size.width * 0.88f).coerceIn(15.dp.toPx(), 26.dp.toPx())
        val capH = 13.dp.toPx()
        val capLeft = cx - capW / 2f
        val capTop = thumbY - capH / 2f

        // Drop shadow under cap
        drawRoundRect(
            color = BpmHardwareColors.BevelShadow,
            topLeft = Offset(capLeft + 1.dp.toPx(), capTop + 1.5.dp.toPx()),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(2.5.dp.toPx())
        )

        val capBrush = if (enabled) {
            Brush.verticalGradient(
                0.0f to BpmHardwareColors.FaderCapTop,
                0.35f to BpmHardwareColors.FaderCapMid,
                0.50f to BpmHardwareColors.FaderCapLow,
                0.65f to BpmHardwareColors.FaderCapMid,
                1.0f to BpmHardwareColors.FaderCapLow
            )
        } else {
            Brush.verticalGradient(
                0.0f to BpmHardwareColors.KeyDisabledTop,
                1.0f to BpmHardwareColors.KeyDisabledBottom
            )
        }
        drawRoundRect(
            brush = capBrush,
            topLeft = Offset(capLeft, capTop),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(2.5.dp.toPx())
        )
        drawRoundRect(
            color = if (enabled) BpmHardwareColors.RimDark else BpmHardwareColors.RimDark.copy(alpha = 0.7f),
            topLeft = Offset(capLeft, capTop),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
            style = Stroke(width = 0.9.dp.toPx())
        )
        // Center metallic indicator groove
        drawLine(
            color = BpmHardwareColors.FaderNotchDark,
            start = Offset(capLeft + 2.dp.toPx(), thumbY - 0.8.dp.toPx()),
            end = Offset(capLeft + capW - 2.dp.toPx(), thumbY - 0.8.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = if (enabled) accent else BpmHardwareColors.SilkscreenDisabled,
            start = Offset(capLeft + 2.dp.toPx(), thumbY + 0.4.dp.toPx()),
            end = Offset(capLeft + capW - 2.dp.toPx(), thumbY + 0.4.dp.toPx()),
            strokeWidth = 1.6.dp.toPx()
        )
    }
}

/**
 * Draw-phase-only BPM Studio Pro hardware LED VU Meter (mono or stereo twin bars)
 * with smooth peak hold and recessed dark meter well.
 */
@Composable
fun TempoVuMeter(
    levelProvider: () -> Float,
    stereo: Boolean = false,
    modifier: Modifier = Modifier
) {
    val peakHolder = remember { FloatArray(1) }

    Canvas(modifier = modifier) {
        val clamped = levelProvider().coerceIn(0f, 1f)
        val nextPeak = VuPeakDecayMath.nextPeak(peakHolder[0], clamped)
        peakHolder[0] = nextPeak

        // Recessed dark meter well
        drawRoundRect(
            color = BpmHardwareColors.LcdTop,
            cornerRadius = CornerRadius(2.dp.toPx())
        )
        drawRoundRect(
            color = BpmHardwareColors.RimSilver.copy(alpha = 0.4f),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = 0.7.dp.toPx())
        )

        val pad = 1.5.dp.toPx()
        val innerW = (size.width - pad * 2f).coerceAtLeast(2f)
        val innerH = (size.height - pad * 2f).coerceAtLeast(4f)
        val segments = 14
        val gap = 1.2.dp.toPx()
        val segH = ((innerH - gap * (segments - 1)) / segments).coerceAtLeast(1.2.dp.toPx())

        val cols = if (stereo && innerW >= 7.dp.toPx()) 2 else 1
        val colGap = if (cols == 2) 1.5.dp.toPx() else 0f
        val colW = (innerW - colGap * (cols - 1)) / cols

        for (col in 0 until cols) {
            val colLevel = if (cols == 2 && col == 1) (clamped * 0.94f).coerceIn(0f, 1f) else clamped
            val litCount = (colLevel * segments + 0.35f).toInt().coerceIn(0, segments)
            val peakIndex = ((nextPeak * segments).toInt() - 1).coerceIn(-1, segments - 1)
            val x = pad + col * (colW + colGap)

            for (i in 0 until segments) {
                val y = pad + innerH - (i + 1) * segH - i * gap
                val active = i < litCount
                val isPeak = i == peakIndex && nextPeak > 0.06f
                val segColor = when {
                    i >= 12 -> BpmHardwareColors.LedRed
                    i >= 9 -> BpmHardwareColors.LedAmber
                    else -> BpmHardwareColors.LedGreen
                }
                drawRoundRect(
                    color = when {
                        active -> segColor
                        isPeak -> segColor.copy(alpha = 0.80f)
                        else -> BpmHardwareColors.LcdSpectrumIdle
                    },
                    topLeft = Offset(x, y),
                    size = Size(colW, segH),
                    cornerRadius = CornerRadius(1.dp.toPx())
                )
            }
        }
    }
}

/**
 * Authentic BPM Studio Pro horizontal hardware slider (Seekbar, Crossfader, Sample Volume/Pitch, Fade Time):
 * - Recessed dark aluminum slot
 * - Optional calibrated silkscreen tick ruler ([showTicks])
 * - 3D Silver/Titanium contoured horizontal fader cap with center indicator groove
 */
@Composable
fun TempoHorizontalSlider(
    valueProvider: () -> Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color,
    secondaryAccent: Color? = null,
    centerMark: Float? = null,
    markerValue: Float? = null,
    resetValue: Float? = null,
    enabled: Boolean = true,
    showTicks: Boolean = false,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestRange by rememberUpdatedState(valueRange)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestReset by rememberUpdatedState(resetValue)

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            var lastTapTimeMs = 0L
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!latestEnabled) return@awaitEachGesture
                val padXPx = 7.dp.toPx()
                val now = System.currentTimeMillis()
                val startPos = down.position
                var moved = false

                latestOnChange(
                    SliderTouchMath.horizontalPositionToValue(
                        xPx = down.position.x,
                        totalWidthPx = size.width.toFloat(),
                        padXPx = padXPx,
                        rangeStart = latestRange.start,
                        rangeEnd = latestRange.endInclusive
                    )
                )

                drag(down.id) { change ->
                    if (abs(change.position.x - startPos.x) > 4f) moved = true
                    change.consume()
                    latestOnChange(
                        SliderTouchMath.horizontalPositionToValue(
                            xPx = change.position.x,
                            totalWidthPx = size.width.toFloat(),
                            padXPx = padXPx,
                            rangeStart = latestRange.start,
                            rangeEnd = latestRange.endInclusive
                        )
                    )
                }

                if (!moved) {
                    val reset = latestReset
                    if (reset != null && now - lastTapTimeMs <= DOUBLE_TAP_WINDOW_MS) {
                        latestOnChange(reset.coerceIn(latestRange.start, latestRange.endInclusive))
                        lastTapTimeMs = 0L
                    } else {
                        lastTapTimeMs = now
                    }
                } else {
                    lastTapTimeMs = 0L
                }
            }
        }
    ) {
        val padX = 7.dp.toPx()
        val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
        val cy = size.height / 2f
        val trackH = 4.5.dp.toPx()
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
        val currentValue = valueProvider()
        val fraction = ((currentValue - valueRange.start) / span).coerceIn(0f, 1f)

        // Optional BPM Studio Pro calibrated ruler ticks along top & bottom of rail
        if (showTicks) {
            val tickSteps = 12
            val tickCol = if (enabled) BpmHardwareColors.FaderScaleTick.copy(alpha = 0.58f) else BpmHardwareColors.SilkscreenDisabled.copy(alpha = 0.35f)
            for (i in 0..tickSteps) {
                val tx = padX + usableW * (i / tickSteps.toFloat())
                val major = i == 0 || i == tickSteps || i == tickSteps / 2
                val hTick = if (major) 2.6.dp.toPx() else 1.6.dp.toPx()
                drawLine(tickCol, Offset(tx, cy - trackH / 2f - 1.dp.toPx() - hTick), Offset(tx, cy - trackH / 2f - 1.dp.toPx()), 0.9.dp.toPx())
                drawLine(tickCol, Offset(tx, cy + trackH / 2f + 1.dp.toPx()), Offset(tx, cy + trackH / 2f + 1.dp.toPx() + hTick), 0.9.dp.toPx())
            }
        }

        // Recessed dark milled groove
        drawRoundRect(
            color = BpmHardwareColors.GrooveBg,
            topLeft = Offset(padX, cy - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
        drawRoundRect(
            color = BpmHardwareColors.RimSilver.copy(alpha = 0.45f),
            topLeft = Offset(padX, cy - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = 0.7.dp.toPx())
        )

        val thumbX = padX + fraction * usableW

        if (centerMark != null) {
            val centerFrac = ((centerMark - valueRange.start) / span).coerceIn(0f, 1f)
            val centerX = padX + centerFrac * usableW
            drawLine(
                color = BpmHardwareColors.FaderScaleDetent.copy(alpha = if (enabled) 0.85f else 0.3f),
                start = Offset(centerX, 1.dp.toPx()),
                end = Offset(centerX, size.height - 1.dp.toPx()),
                strokeWidth = 1.2.dp.toPx()
            )
            val fillLeft = minOf(centerX, thumbX)
            val fillWidth = abs(thumbX - centerX)
            val fillColor = if (secondaryAccent != null && thumbX > centerX) secondaryAccent else accent
            drawRoundRect(
                color = fillColor.copy(alpha = if (enabled) 0.82f else 0.25f),
                topLeft = Offset(fillLeft, cy - trackH / 2f + 0.8f),
                size = Size(fillWidth, (trackH - 1.6f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(1.5.dp.toPx())
            )
        } else {
            drawRoundRect(
                color = accent.copy(alpha = if (enabled) 0.85f else 0.24f),
                topLeft = Offset(padX + 0.8f, cy - trackH / 2f + 0.8f),
                size = Size((thumbX - padX - 0.8f).coerceAtLeast(0f), (trackH - 1.6f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(1.5.dp.toPx())
            )
        }

        if (markerValue != null && markerValue > valueRange.start) {
            val markerFrac = ((markerValue - valueRange.start) / span).coerceIn(0f, 1f)
            val mx = padX + markerFrac * usableW
            drawLine(
                color = BpmHardwareColors.LedRed,
                start = Offset(mx, 1.dp.toPx()),
                end = Offset(mx, size.height - 1.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }

        val capHighlight = when {
            !enabled -> BpmHardwareColors.SilkscreenDisabled
            secondaryAccent != null && centerMark != null -> when (SliderTouchMath.crossfaderZone(fraction)) {
                -1 -> accent
                1 -> secondaryAccent
                else -> BpmHardwareColors.LcdDigits
            }
            else -> accent
        }

        // 3D Contoured Silver / Titanium Horizontal Fader Cap
        val capW = 11.dp.toPx()
        val capH = (size.height * 0.82f).coerceIn(11.dp.toPx(), 20.dp.toPx())
        val capLeft = thumbX - capW / 2f
        val capTop = cy - capH / 2f

        drawRoundRect(
            color = BpmHardwareColors.BevelShadow,
            topLeft = Offset(capLeft + 1.dp.toPx(), capTop + 1.2.dp.toPx()),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(2.5.dp.toPx())
        )
        val capBrush = if (enabled) {
            Brush.horizontalGradient(
                0.0f to BpmHardwareColors.FaderCapTop,
                0.35f to BpmHardwareColors.FaderCapMid,
                0.50f to BpmHardwareColors.FaderCapLow,
                0.65f to BpmHardwareColors.FaderCapMid,
                1.0f to BpmHardwareColors.FaderCapLow
            )
        } else {
            Brush.horizontalGradient(
                0.0f to BpmHardwareColors.KeyDisabledTop,
                1.0f to BpmHardwareColors.KeyDisabledBottom
            )
        }
        drawRoundRect(
            brush = capBrush,
            topLeft = Offset(capLeft, capTop),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(2.5.dp.toPx())
        )
        drawRoundRect(
            color = BpmHardwareColors.RimDark,
            topLeft = Offset(capLeft, capTop),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
            style = Stroke(width = 0.9.dp.toPx())
        )
        drawLine(
            color = capHighlight,
            start = Offset(thumbX, capTop + 2.dp.toPx()),
            end = Offset(thumbX, capTop + capH - 2.dp.toPx()),
            strokeWidth = 1.8.dp.toPx()
        )
    }
}
