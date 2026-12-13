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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.dskilushang.bpmdskstudio.ui.theme.SliderTouchMath
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.VuPeakDecayMath
import kotlin.math.abs

private const val DOUBLE_TAP_WINDOW_MS = 280L

/**
 * Precision vertical DJ channel fader using padding-aware coordinate mapping and
 * immediate press-and-drag handling (zero 300ms single-tap latency), while still
 * supporting quick double-tap reset to [resetValue].
 */
@Composable
fun TempoVerticalFader(
    value: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    resetValue: Float = 0.85f,
    enabled: Boolean = true,
    centerDetent: Boolean = false,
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

                // Immediate tactile response on touch down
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
        val tickColor = if (enabled) TempoDecksColors.FaderTick else TempoDecksColors.ControlDisabledBorder
        val tickOuter = (size.width * 0.42f).coerceIn(7.dp.toPx(), 10.dp.toPx())
        val tickInner = (trackW / 2f) + 2.dp.toPx()

        val steps = if (centerDetent) 8 else 4
        for (i in 0..steps) {
            val ty = padY + usableH * (i / steps.toFloat())
            val isCenter = centerDetent && i == steps / 2
            val stroke = if (isCenter) 1.6.dp.toPx() else 1.dp.toPx()
            val c = if (isCenter && enabled) TempoDecksColors.CenterDetent else tickColor
            drawLine(c, Offset(cx - tickOuter, ty), Offset(cx - tickInner, ty), stroke)
            drawLine(c, Offset(cx + tickInner, ty), Offset(cx + tickOuter, ty), stroke)
        }

        drawRoundRect(
            color = TempoDecksColors.TrackRailBg,
            topLeft = Offset(cx - trackW / 2f, padY),
            size = Size(trackW, usableH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )

        val thumbY = padY + (1f - clamped) * usableH
        if (!centerDetent) {
            drawRoundRect(
                color = if (enabled) accent.copy(alpha = 0.80f) else TempoDecksColors.TextDisabled.copy(alpha = 0.25f),
                topLeft = Offset(cx - trackW / 2f, thumbY),
                size = Size(trackW, (padY + usableH - thumbY).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
        } else {
            val centerY = padY + usableH * 0.5f
            val top = minOf(centerY, thumbY)
            val fillH = abs(thumbY - centerY)
            drawRoundRect(
                color = if (enabled) accent.copy(alpha = 0.80f) else TempoDecksColors.TextDisabled.copy(alpha = 0.25f),
                topLeft = Offset(cx - trackW / 2f, top),
                size = Size(trackW, fillH),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
        }

        val capW = (size.width * 0.86f).coerceAtLeast(16.dp.toPx())
        val capH = 12.dp.toPx()
        drawRoundRect(
            color = if (enabled) TempoDecksColors.FaderCapBg else TempoDecksColors.ControlDisabledBg,
            topLeft = Offset(cx - capW / 2f, thumbY - capH / 2f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )
        drawLine(
            color = if (enabled) accent else TempoDecksColors.TextDisabled,
            start = Offset(cx - capW / 2f + 2.dp.toPx(), thumbY),
            end = Offset(cx + capW / 2f - 2.dp.toPx(), thumbY),
            strokeWidth = 2.dp.toPx()
        )
    }
}

/**
 * Draw-phase-only LED VU Meter with smooth visual peak hold.
 * Reading [levelProvider] inside Canvas prevents 65 ms telemetry from triggering Compose recomposition.
 */
@Composable
fun TempoVuMeter(
    levelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val peakHolder = remember { FloatArray(1) }

    Canvas(modifier = modifier) {
        val clamped = levelProvider().coerceIn(0f, 1f)
        val nextPeak = VuPeakDecayMath.nextPeak(peakHolder[0], clamped)
        peakHolder[0] = nextPeak

        val segments = 12
        val gap = 1.5.dp.toPx()
        val segH = ((size.height - gap * (segments - 1)) / segments).coerceAtLeast(1.5.dp.toPx())
        val litCount = (clamped * segments + 0.35f).toInt().coerceIn(0, segments)
        val peakIndex = ((nextPeak * segments).toInt() - 1).coerceIn(-1, segments - 1)

        for (i in 0 until segments) {
            val y = size.height - (i + 1) * segH - i * gap
            val active = i < litCount
            val isPeak = i == peakIndex && nextPeak > 0.06f
            val segColor = when {
                i >= 10 -> TempoDecksColors.DangerAccent
                i >= 7 -> TempoDecksColors.DeckAAccent
                else -> TempoDecksColors.SuccessAccent
            }
            drawRoundRect(
                color = when {
                    active -> segColor
                    isPeak -> segColor.copy(alpha = 0.75f)
                    else -> TempoDecksColors.VuSegmentIdle
                },
                topLeft = Offset(0f, y),
                size = Size(size.width, segH),
                cornerRadius = CornerRadius(1.5.dp.toPx())
            )
        }
    }
}

/**
 * Precision horizontal DJ slider (SeekBar, Crossfader, EQ band, Duration, Pad Volume).
 *
 * Accepts a [valueProvider] lambda so high-frequency playheads & live Auto Fade crossfaders
 * redraw in the Canvas draw phase without recomposing parent layouts.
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
        val trackH = 4.dp.toPx()
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
        val currentValue = valueProvider()
        val fraction = ((currentValue - valueRange.start) / span).coerceIn(0f, 1f)

        drawRoundRect(
            color = TempoDecksColors.TrackRailBg,
            topLeft = Offset(padX, cy - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(2.dp.toPx())
        )

        val thumbX = padX + fraction * usableW

        if (centerMark != null) {
            val centerFrac = ((centerMark - valueRange.start) / span).coerceIn(0f, 1f)
            val centerX = padX + centerFrac * usableW
            drawLine(
                color = TempoDecksColors.CenterDetent,
                start = Offset(centerX, 2.dp.toPx()),
                end = Offset(centerX, size.height - 2.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            val fillLeft = minOf(centerX, thumbX)
            val fillWidth = abs(thumbX - centerX)
            val fillColor = if (secondaryAccent != null && thumbX > centerX) secondaryAccent else accent
            drawRoundRect(
                color = fillColor.copy(alpha = if (enabled) 0.82f else 0.30f),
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
                color = TempoDecksColors.DangerAccent,
                start = Offset(mx, 1.dp.toPx()),
                end = Offset(mx, size.height - 1.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }

        // Crossfader cap center line adapts chromatically: Deck A (Amber), Center (White), Deck B (Cyan)
        val capHighlight = when {
            !enabled -> TempoDecksColors.TextDisabled
            secondaryAccent != null && centerMark != null -> when (SliderTouchMath.crossfaderZone(fraction)) {
                -1 -> accent
                1 -> secondaryAccent
                else -> TempoDecksColors.TextPrimary
            }
            else -> accent
        }

        val capW = 10.dp.toPx()
        val capH = (size.height * 0.78f).coerceIn(12.dp.toPx(), 20.dp.toPx())
        drawRoundRect(
            color = if (enabled) TempoDecksColors.FaderCapBg else TempoDecksColors.ControlDisabledBg,
            topLeft = Offset(thumbX - capW / 2f, cy - capH / 2f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(3.dp.toPx())
        )
        drawLine(
            color = capHighlight,
            start = Offset(thumbX, cy - capH / 2f + 2.dp.toPx()),
            end = Offset(thumbX, cy + capH / 2f - 2.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
    }
}
