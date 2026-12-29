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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.components.TempoVerticalFader
import com.dskilushang.bpmdskstudio.ui.components.TempoVuMeter
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareMath
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.bpmBrushedFaceplate
import com.dskilushang.bpmdskstudio.ui.theme.bpmRecessedLcd
import kotlin.math.abs

/**
 * Module 4 — Authentic ALCATECH BPM Studio Pro MIXER Hardware Rack.
 *
 * Faithful side-by-side channel strip organization:
 * - PLAYER A: LCD dB readout, real GAIN trim, stereo VU meter, calibrated metallic fader, MON (disabled), MUTE (real)
 * - PLAYER B: LCD dB readout, real GAIN trim, stereo VU meter, calibrated metallic fader, MON (disabled), MUTE (real)
 * - SAMPLER:  selected pad real volume fader, playing LED, MON (disabled), STOP ALL (real)
 * - MASTER:   LCD dB readout, stereo Master VU meter, calibrated Master fader, AGC (disabled), MUTE (real)
 */
@Composable
internal fun BpmStudioMixerRack(
    state: MixerConsoleState,
    telemetry: StudioTelemetryState,
    samplePads: List<SamplePadConfig>,
    compact: Boolean,
    onDeckAVolumeChange: (Float) -> Unit,
    onDeckBVolumeChange: (Float) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onToggleDeckAMute: () -> Unit,
    onToggleDeckBMute: () -> Unit,
    onToggleMasterMute: () -> Unit,
    onDeckGainChange: (Int, Float) -> Unit,
    onSamplePadVolumeChange: (Int, Float) -> Unit,
    onStopAllSamplePads: () -> Unit,
    onToggleDeckAPfl: () -> Unit = {},
    onToggleDeckBPfl: () -> Unit = {},
    onToggleSamplePfl: () -> Unit = {},
    onToggleMasterAgc: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeSamplePad = remember(samplePads) {
        samplePads.firstOrNull { it.playing }
            ?: samplePads.firstOrNull { it.hasAssignedSample }
            ?: samplePads.firstOrNull()
    }

    Row(
        modifier = modifier
            .testTag("bpm_mixer_rack")
            .fillMaxSize()
            .padding(horizontal = if (compact) 2.dp else 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
    ) {
        BpmMixerChannelStrip(
            title = if (compact) "PL A" else "PLAYER A",
            volume = state.deckAVolume,
            muted = state.deckAMuted,
            accent = BpmHardwareColors.LcdAmber,
            levelProvider = { if (state.deckAMuted) 0f else telemetry.deckALevel },
            gainDb = state.deckAEq.gainDb,
            onGainChange = { onDeckGainChange(0, it) },
            onVolumeChange = onDeckAVolumeChange,
            auxActionLabel = "MON",
            auxActionActive = state.deckAPfl,
            auxActionAccent = BpmHardwareColors.LcdCurveCyan,
            onAuxAction = onToggleDeckAPfl,
            auxActionTag = "mixer_mon_a",
            primaryActionLabel = "MUTE",
            primaryActionActive = state.deckAMuted,
            primaryActionAccent = BpmHardwareColors.LedRed,
            onPrimaryAction = onToggleDeckAMute,
            compact = compact,
            stripTag = "mixer_strip_a",
            actionTag = "mixer_mute_a",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        BpmMixerChannelStrip(
            title = if (compact) "PL B" else "PLAYER B",
            volume = state.deckBVolume,
            muted = state.deckBMuted,
            accent = BpmHardwareColors.LcdCurveCyan,
            levelProvider = { if (state.deckBMuted) 0f else telemetry.deckBLevel },
            gainDb = state.deckBEq.gainDb,
            onGainChange = { onDeckGainChange(1, it) },
            onVolumeChange = onDeckBVolumeChange,
            auxActionLabel = "MON",
            auxActionActive = state.deckBPfl,
            auxActionAccent = BpmHardwareColors.LcdCurveCyan,
            onAuxAction = onToggleDeckBPfl,
            auxActionTag = "mixer_mon_b",
            primaryActionLabel = "MUTE",
            primaryActionActive = state.deckBMuted,
            primaryActionAccent = BpmHardwareColors.LedRed,
            onPrimaryAction = onToggleDeckBMute,
            compact = compact,
            stripTag = "mixer_strip_b",
            actionTag = "mixer_mute_b",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        BpmMixerChannelStrip(
            title = if (compact) {
                "SMP${(activeSamplePad?.padIndex ?: 0) + 1}"
            } else {
                "SAMPLER P${(activeSamplePad?.padIndex ?: 0) + 1}"
            },
            volume = activeSamplePad?.volume ?: 0.85f,
            muted = false,
            accent = BpmHardwareColors.LedGreen,
            levelProvider = { telemetry.sampleMixLevel },
            gainDb = null,
            onGainChange = null,
            onVolumeChange = { vol ->
                val padIdx = activeSamplePad?.padIndex ?: 0
                onSamplePadVolumeChange(padIdx, vol)
            },
            auxActionLabel = "MON",
            auxActionActive = state.samplePfl,
            auxActionAccent = BpmHardwareColors.LcdCurveCyan,
            onAuxAction = onToggleSamplePfl,
            auxActionTag = "mixer_mon_sampler",
            primaryActionLabel = "STOP",
            primaryActionActive = telemetry.samplePadsPlayingMask != 0,
            primaryActionAccent = BpmHardwareColors.LedAmber,
            onPrimaryAction = onStopAllSamplePads,
            compact = compact,
            stripTag = "mixer_strip_sampler",
            actionTag = "mixer_stop_sampler",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        BpmMixerChannelStrip(
            title = if (compact) "MSTR" else "MASTER",
            volume = state.masterVolume,
            muted = state.masterMuted,
            accent = BpmHardwareColors.LcdDigits,
            levelProvider = { if (state.masterMuted) 0f else telemetry.masterLevel },
            gainDb = null,
            onGainChange = null,
            onVolumeChange = onMasterVolumeChange,
            auxActionLabel = "AGC",
            auxActionActive = state.masterAgcEnabled,
            auxActionAccent = BpmHardwareColors.LedGreen,
            onAuxAction = onToggleMasterAgc,
            auxActionTag = "mixer_agc_master",
            primaryActionLabel = "MUTE",
            primaryActionActive = state.masterMuted,
            primaryActionAccent = BpmHardwareColors.LedRed,
            onPrimaryAction = onToggleMasterMute,
            compact = compact,
            stripTag = "mixer_strip_master",
            actionTag = "mixer_mute_master",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun BpmMixerChannelStrip(
    title: String,
    volume: Float,
    muted: Boolean,
    accent: Color,
    levelProvider: () -> Float,
    gainDb: Float?,
    onGainChange: ((Float) -> Unit)?,
    onVolumeChange: (Float) -> Unit,
    auxActionLabel: String,
    auxActionActive: Boolean,
    auxActionAccent: Color,
    onAuxAction: () -> Unit,
    auxActionTag: String,
    primaryActionLabel: String,
    primaryActionActive: Boolean,
    primaryActionAccent: Color,
    onPrimaryAction: () -> Unit,
    compact: Boolean,
    stripTag: String,
    actionTag: String,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val dbText = BpmHardwareMath.linearVolumeToDbString(volume, muted)

    Column(
        modifier = modifier
            .testTag(stripTag)
            .bpmBrushedFaceplate(
                cornerRadius = 4.dp,
                borderColor = if (muted) BpmHardwareColors.LedRed.copy(alpha = 0.65f) else BpmHardwareColors.RimSilver.copy(alpha = 0.65f)
            )
            .padding(horizontal = if (compact) 3.dp else 5.dp, vertical = if (compact) 2.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp)
    ) {
        // Channel Header + LCD dB Readout (exact BPM Studio Pro Mixer strip top)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = accent,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .bpmRecessedLcd(cornerRadius = 2.dp)
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = dbText,
                    color = if (muted) BpmHardwareColors.LedRed else BpmHardwareColors.LcdDigits,
                    fontFamily = FontFamily.Monospace,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // Optional real GAIN trim slider (replaces BPM Studio Pro top horizontal trim slot)
        if (!compact && gainDb != null && onGainChange != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "GN",
                    color = BpmHardwareColors.SilkscreenSubtle,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                TempoHorizontalSlider(
                    valueProvider = { gainDb },
                    valueRange = -12f..12f,
                    accent = accent,
                    centerMark = 0f,
                    resetValue = 0f,
                    onValueChange = onGainChange,
                    modifier = Modifier
                        .weight(1f)
                        .height(13.dp)
                )
            }
        }

        // Twin Stereo VU Meter (left) + Calibrated Metallic Vertical Fader (right) — exact BPM Studio Pro order!
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TempoVuMeter(
                levelProvider = levelProvider,
                stereo = !compact,
                modifier = Modifier
                    .width(if (compact) 8.dp else 14.dp)
                    .fillMaxHeight()
            )
            TempoVerticalFader(
                value = volume,
                accent = accent,
                onValueChange = onVolumeChange,
                resetValue = 0.85f,
                modifier = Modifier
                    .width(if (compact) 22.dp else 28.dp)
                    .fillMaxHeight()
            )
        }

        // Bottom hardware switches: MON (PFL Split-Cue) / AGC (Master RMS) + MUTE / STOP
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            TempoActionButton(
                label = auxActionLabel,
                accent = auxActionAccent,
                style = TempoButtonStyle.PILL,
                active = auxActionActive,
                height = if (compact) 17.dp else 19.dp,
                horizontalPadding = 2.dp,
                onClick = onAuxAction,
                modifier = Modifier
                    .testTag(auxActionTag)
                    .weight(1f)
            )
            TempoActionButton(
                label = primaryActionLabel,
                accent = primaryActionAccent,
                style = TempoButtonStyle.PILL,
                active = primaryActionActive,
                height = if (compact) 17.dp else 19.dp,
                horizontalPadding = 2.dp,
                onClick = onPrimaryAction,
                modifier = Modifier
                    .testTag(actionTag)
                    .weight(1f)
            )
        }
    }
}

/**
 * Module 5 — Authentic ALCATECH BPM Studio Pro EQUALIZER Hardware Rack.
 *
 * Faithful hardware presentation with 100% honest real JUCE 3-band EQ DSP:
 * - Top recessed LCD plotting the live continuous frequency response curve (LOW / MID / HIGH + GAIN)
 * - 4 calibrated vertical metallic faders (GAIN, LOW, MID, HIGH) with 0 dB detents & double-tap reset
 * - Bottom authentic BPM Studio Pro control strip: PLAYER [A] [B] | [ON] bypass switch | [R] reset | OVER LED
 */
@Composable
internal fun BpmStudioEqualizerRack(
    deckAEq: DeckEqState,
    deckBEq: DeckEqState,
    telemetry: StudioTelemetryState,
    compact: Boolean,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onToggleDeckEqEnabled: (Int) -> Unit,
    onResetDeckEq: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    var selectedDeck by remember { mutableIntStateOf(0) }
    val activeEq = if (selectedDeck == 0) deckAEq else deckBEq
    val activeAccent = if (selectedDeck == 0) BpmHardwareColors.LcdAmber else BpmHardwareColors.LcdCurveCyan
    val liveLevel = if (selectedDeck == 0) telemetry.deckALevel else telemetry.deckBLevel
    val preFaderPeak = if (selectedDeck == 0) telemetry.deckAPreFaderPeak else telemetry.deckBPreFaderPeak
    val overload = telemetry.masterLimiterGrDb <= -1.0f ||
        preFaderPeak >= 2.0f ||
        BpmHardwareMath.isEqOverload(activeEq, liveLevel, activeEq.enabled)

    Column(
        modifier = modifier
            .testTag("bpm_equalizer_rack")
            .fillMaxSize()
            .bpmBrushedFaceplate(cornerRadius = 4.dp)
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 2.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        // 1. Authentic BPM Studio Pro Graphic Response Curve LCD
        BpmEqCurveLcd(
            deckLabel = if (selectedDeck == 0) "PL A" else "PL B",
            eq = activeEq,
            accent = activeAccent,
            compact = compact,
            modifier = Modifier
                .testTag("eq_curve_lcd")
                .fillMaxWidth()
                .height(if (compact) 26.dp else 44.dp)
        )

        // 2. Calibrated Vertical Metallic EQ Faders (Real JUCE 3-Band EQ + Input Trim)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            BpmEqVerticalBand(
                label = "GAIN",
                subLabel = "TRIM",
                valueDb = activeEq.gainDb,
                minDb = -12f,
                maxDb = 12f,
                accent = activeAccent,
                enabled = true,
                compact = compact,
                onValueChange = { onDeckGainChange(selectedDeck, it) },
                modifier = Modifier
                    .testTag("eq_fader_gain")
                    .weight(1f)
                    .fillMaxHeight()
            )
            BpmEqVerticalBand(
                label = "LOW",
                subLabel = "110Hz",
                valueDb = activeEq.lowDb,
                minDb = -18f,
                maxDb = 12f,
                accent = activeAccent,
                enabled = activeEq.enabled,
                compact = compact,
                onValueChange = { onDeckEqChange(selectedDeck, 0, it) },
                modifier = Modifier
                    .testTag("eq_fader_low")
                    .weight(1f)
                    .fillMaxHeight()
            )
            BpmEqVerticalBand(
                label = "MID",
                subLabel = "1kHz",
                valueDb = activeEq.midDb,
                minDb = -18f,
                maxDb = 12f,
                accent = activeAccent,
                enabled = activeEq.enabled,
                compact = compact,
                onValueChange = { onDeckEqChange(selectedDeck, 1, it) },
                modifier = Modifier
                    .testTag("eq_fader_mid")
                    .weight(1f)
                    .fillMaxHeight()
            )
            BpmEqVerticalBand(
                label = "HIGH",
                subLabel = "5kHz",
                valueDb = activeEq.highDb,
                minDb = -18f,
                maxDb = 12f,
                accent = activeAccent,
                enabled = activeEq.enabled,
                compact = compact,
                onValueChange = { onDeckEqChange(selectedDeck, 2, it) },
                modifier = Modifier
                    .testTag("eq_fader_high")
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        // 3. Bottom BPM Studio Pro Equalizer Control Strip: PLAYER [A][B] | [ON] | [R] | OVER LED
        val btnH = if (compact) 17.dp else 21.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = if (compact) "PL" else "PLAYER",
                color = BpmHardwareColors.SilkscreenSubtle,
                fontSize = metrics.microFontSp.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            TempoActionButton(
                label = "A",
                accent = BpmHardwareColors.LcdAmber,
                style = TempoButtonStyle.PILL,
                active = selectedDeck == 0,
                height = btnH,
                horizontalPadding = 6.dp,
                onClick = { selectedDeck = 0 },
                modifier = Modifier.testTag("eq_select_deck_a")
            )
            TempoActionButton(
                label = "B",
                accent = BpmHardwareColors.LcdCurveCyan,
                style = TempoButtonStyle.PILL,
                active = selectedDeck == 1,
                height = btnH,
                horizontalPadding = 6.dp,
                onClick = { selectedDeck = 1 },
                modifier = Modifier.testTag("eq_select_deck_b")
            )
            TempoActionButton(
                label = if (activeEq.enabled) "ON" else "OFF",
                accent = BpmHardwareColors.LedGreen,
                style = TempoButtonStyle.PILL,
                active = activeEq.enabled,
                height = btnH,
                horizontalPadding = 6.dp,
                onClick = { onToggleDeckEqEnabled(selectedDeck) },
                modifier = Modifier.testTag("eq_toggle_on")
            )
            TempoActionButton(
                label = "R",
                accent = BpmHardwareColors.LcdDigits,
                style = TempoButtonStyle.PILL,
                height = btnH,
                horizontalPadding = 6.dp,
                onClick = { onResetDeckEq(selectedDeck) },
                modifier = Modifier.testTag("eq_reset_btn")
            )
            Box(modifier = Modifier.weight(1f))
            // Authentic OVER (clip) hardware LED
            Row(
                modifier = Modifier.testTag("eq_over_led"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (overload) BpmHardwareColors.LedRed else BpmHardwareColors.LedOff)
                        .border(0.6.dp, BpmHardwareColors.RimDark, CircleShape)
                )
                Text(
                    text = "OVER",
                    color = if (overload) BpmHardwareColors.LedRed else BpmHardwareColors.SilkscreenSubtle,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BpmEqVerticalBand(
    label: String,
    subLabel: String,
    valueDb: Float,
    minDb: Float,
    maxDb: Float,
    accent: Color,
    enabled: Boolean,
    compact: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val modified = abs(valueDb) >= 0.4f
    val zeroDetent = BpmHardwareMath.dbToNormalized(0f, minDb, maxDb)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        if (!compact) {
            Box(
                modifier = Modifier
                    .bpmRecessedLcd(cornerRadius = 2.dp)
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = DjConsoleMath.formatDb(valueDb),
                    color = when {
                        !enabled -> BpmHardwareColors.SilkscreenDisabled
                        modified -> accent
                        else -> BpmHardwareColors.LcdDigits
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
        TempoVerticalFader(
            value = BpmHardwareMath.dbToNormalized(valueDb, minDb, maxDb),
            accent = accent,
            resetValue = zeroDetent,
            enabled = enabled,
            centerDetent = true,
            detentPosition = zeroDetent,
            onValueChange = { norm -> onValueChange(BpmHardwareMath.normalizedToDb(norm, minDb, maxDb)) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
        Text(
            text = if (compact) "$label ${DjConsoleMath.formatDb(valueDb)}" else "$label · $subLabel",
            color = if (modified && enabled) accent else BpmHardwareColors.SilkscreenText,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun BpmEqCurveLcd(
    deckLabel: String,
    eq: DeckEqState,
    accent: Color,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Box(
        modifier = modifier.bpmRecessedLcd(cornerRadius = 3.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 5.dp.toPx()
            val padY = 4.dp.toPx()
            val w = (size.width - padX * 2f).coerceAtLeast(1f)
            val h = (size.height - padY * 2f).coerceAtLeast(1f)

            // 0 dB center reference line (mapped inside -18..+14 dB range)
            val zeroY = padY + (1f - BpmHardwareMath.dbToNormalized(0f, -18f, 14f)) * h
            drawLine(
                color = BpmHardwareColors.LcdGrid,
                start = Offset(padX, zeroY),
                end = Offset(padX + w, zeroY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
            )

            // Vertical band markers (LOW 0.16, MID 0.50, HIGH 0.84)
            listOf(0.16f, 0.50f, 0.84f).forEach { frac ->
                val gx = padX + frac * w
                drawLine(
                    color = BpmHardwareColors.LcdGrid.copy(alpha = 0.7f),
                    start = Offset(gx, padY),
                    end = Offset(gx, padY + h),
                    strokeWidth = 0.8.dp.toPx()
                )
            }

            val path = Path()
            val steps = 44
            for (i in 0..steps) {
                val xFrac = i / steps.toFloat()
                val db = BpmHardwareMath.evaluateEqCurveDb(eq, xFrac, eq.enabled)
                val yNorm = BpmHardwareMath.dbToNormalized(db, -18f, 14f)
                val px = padX + xFrac * w
                val py = padY + (1f - yNorm) * h
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }

            drawPath(
                path = path,
                color = if (eq.enabled) accent else BpmHardwareColors.SilkscreenDisabled,
                style = Stroke(width = if (eq.enabled) 1.8.dp.toPx() else 1.dp.toPx())
            )
        }

        Text(
            text = deckLabel,
            color = accent.copy(alpha = 0.92f),
            fontFamily = FontFamily.Monospace,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )

        if (!compact) {
            Text(
                text = if (eq.enabled) {
                    "G:${DjConsoleMath.formatDb(eq.gainDb)}  L:${DjConsoleMath.formatDb(eq.lowDb)}  M:${DjConsoleMath.formatDb(eq.midDb)}  H:${DjConsoleMath.formatDb(eq.highDb)}"
                } else {
                    "BYPASS (0 dB)"
                },
                color = if (eq.enabled) BpmHardwareColors.LcdDigits.copy(alpha = 0.78f) else BpmHardwareColors.SilkscreenDisabled,
                fontFamily = FontFamily.Monospace,
                fontSize = metrics.microFontSp.sp,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}
