package com.dskilushang.bpmdskstudio.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dskilushang.bpmdskstudio.DeckEqState
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Authentic BPM Studio Pro Original — Silver / Titanium Hardware Design System.
 *
 * Models the brushed metallic faceplates, 3D beveled keycaps, deep navy-obsidian LCDs,
 * classic amber/silver/red digital readouts, and realistic metallic fader caps of
 * ALCATECH BPM Studio 4 Pro, optimized for GPU efficiency on Android 14 Go (Z2453).
 */
object BpmHardwareColors {
    // Outer Rack Chassis & Brushed Titanium / Silver Faceplates
    val ChassisBg = Color(0xFF0E1217)
    val TitaniumSpecular = Color(0xFF8E9AA8)
    val TitaniumTop = Color(0xFF47505C)
    val TitaniumMid = Color(0xFF333B46)
    val TitaniumLow = Color(0xFF252C35)
    val TitaniumDeep = Color(0xFF1A2028)
    val BrushedGrainLight = Color(0x16FFFFFF)
    val BrushedGrainDark = Color(0x22000000)

    // Metallic Bevels & Trim
    val BevelHighlight = Color(0x66D7E1EC)
    val BevelHighlightStrong = Color(0x99EBF2FA)
    val BevelShadow = Color(0xCC06080B)
    val RimSilver = Color(0xFF5D6878)
    val RimDark = Color(0xFF141920)
    val GrooveBg = Color(0xFF0A0D12)
    val SilkscreenText = Color(0xFFDCE4EE)
    val SilkscreenSubtle = Color(0xFFA8B5C4)
    val SilkscreenDisabled = Color(0xFF626E7D)

    // Recessed Deep Navy-Obsidian LCD Screens (Original BPM Studio Pro)
    val LcdTop = Color(0xFF060B17)
    val LcdBottom = Color(0xFF0C1528)
    val LcdGrid = Color(0xFF192842)
    val LcdBorderOuter = Color(0xFF5A6676)
    val LcdBorderInner = Color(0xFF04070E)
    val LcdAmber = Color(0xFFF3B13F)
    val LcdDigits = Color(0xFFEDF5FF)
    val LcdBpmRed = Color(0xFFFF4B4B)
    val LcdCurveBlue = Color(0xFF58A6FF)
    val LcdCurveAmber = Color(0xFFF5B841)
    val LcdCurveCyan = Color(0xFF47D7C8)
    val LcdSpectrumIdle = Color(0xFF1B2B46)

    // 3D Beveled Hardware Keycaps
    val KeySilverTop = Color(0xFF5B6573)
    val KeySilverMid = Color(0xFF3C4450)
    val KeySilverBottom = Color(0xFF282E37)
    val KeyPressedTop = Color(0xFF242A33)
    val KeyPressedBottom = Color(0xFF3A4350)
    val KeyDisabledTop = Color(0xFF2B313A)
    val KeyDisabledBottom = Color(0xFF20252D)

    // Iconic BPM Studio Pro Deck Transport Keycaps
    val CueRedTop = Color(0xFFE53935)
    val CueRedMid = Color(0xFFC61F1F)
    val CueRedBottom = Color(0xFF8E1111)
    val CueRedBevel = Color(0xFFFF8A80)
    val CueRedDisabledTop = Color(0xFF5E2626)
    val CueRedDisabledBottom = Color(0xFF3D1717)

    val PlayGreenTop = Color(0xFF2ECC61)
    val PlayGreenMid = Color(0xFF1EA047)
    val PlayGreenBottom = Color(0xFF116D2D)
    val PlayGreenBevel = Color(0xFF8BF5AE)
    val PlayGreenDisabledTop = Color(0xFF214A2E)
    val PlayGreenDisabledBottom = Color(0xFF16321F)

    val CupSteelTop = Color(0xFF424A56)
    val CupSteelMid = Color(0xFF2C323B)
    val CupSteelBottom = Color(0xFF1B2027)

    // Metallic Sphere (TIME / LOOP round buttons)
    val SphereSpecular = Color(0xFFD6E0EC)
    val SphereMid = Color(0xFF6B7786)
    val SphereDark = Color(0xFF272E38)

    // Hardware LEDs
    val LedGreen = Color(0xFF2EE66B)
    val LedAmber = Color(0xFFFFBC42)
    val LedRed = Color(0xFFFF4545)
    val LedCyan = Color(0xFF47D7C8)
    val LedOff = Color(0xFF252D38)

    // 3D Contoured Silver/Titanium Fader Caps & Scales
    val FaderCapTop = Color(0xFFCFD8E3)
    val FaderCapMid = Color(0xFF8995A5)
    val FaderCapLow = Color(0xFF4B5563)
    val FaderCapDisabled = Color(0xFF3A424E)
    val FaderNotchDark = Color(0xFF10141A)
    val FaderScaleTick = Color(0xFF97A4B5)
    val FaderScaleDetent = Color(0xFFF3B13F)

    // Playlist / Archive Deep Navy Rows (Authentic BPM Studio Pro Lists)
    val ListBg = Color(0xFF090F1D)
    val ListRowEven = Color(0xFF0E1629)
    val ListRowOdd = Color(0xFF0A1120)
    val ListRowSelected = Color(0xFF1E3256)
    val ListHeaderBg = Color(0xFF1D2430)

    // Deterministic hex constants for visual alignment unit tests
    const val HEX_TITANIUM_TOP = 0xFF47505CL
    const val HEX_TITANIUM_MID = 0xFF333B46L
    const val HEX_LCD_TOP = 0xFF060B17L
    const val HEX_LCD_AMBER = 0xFFF3B13FL
    const val HEX_CUE_RED = 0xFFE53935L
    const val HEX_PLAY_GREEN = 0xFF2ECC61L
}

/**
 * Brushed Silver / Titanium hardware faceplate with subtle horizontal micro-grain,
 * top-left specular bevel highlight, and bottom-right dark recess shadow.
 */
fun Modifier.bpmBrushedFaceplate(
    cornerRadius: Dp = 6.dp,
    borderColor: Color = BpmHardwareColors.RimSilver,
    activeAccent: Color? = null,
    elevated: Boolean = false
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawBehind {
        val radiusPx = cornerRadius.toPx()
        val cr = CornerRadius(radiusPx, radiusPx)
        val topC = if (elevated) BpmHardwareColors.KeySilverTop.copy(alpha = 0.72f) else BpmHardwareColors.TitaniumTop
        val midC = if (elevated) BpmHardwareColors.TitaniumMid else BpmHardwareColors.TitaniumMid
        val lowC = if (elevated) BpmHardwareColors.TitaniumLow else BpmHardwareColors.TitaniumLow
        val deepC = BpmHardwareColors.TitaniumDeep

        drawRoundRect(
            brush = Brush.verticalGradient(
                0.0f to topC,
                0.14f to midC,
                0.78f to lowC,
                1.0f to deepC
            ),
            cornerRadius = cr
        )

        // Subtle brushed titanium horizontal grain (fast line strokes, zero bitmap alloc)
        val stepPx = 3.5.dp.toPx().coerceAtLeast(2f)
        var y = stepPx
        var toggle = false
        while (y < size.height - 2f) {
            drawLine(
                color = if (toggle) BpmHardwareColors.BrushedGrainLight else BpmHardwareColors.BrushedGrainDark,
                start = Offset(2f, y),
                end = Offset(size.width - 2f, y),
                strokeWidth = 0.8f
            )
            y += stepPx
            toggle = !toggle
        }

        // Top & left metallic specular highlight
        val inset = 1.dp.toPx()
        drawLine(
            color = BpmHardwareColors.BevelHighlight,
            start = Offset(radiusPx * 0.5f, inset),
            end = Offset(size.width - radiusPx * 0.5f, inset),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = BpmHardwareColors.BevelHighlight.copy(alpha = 0.25f),
            start = Offset(inset, radiusPx * 0.5f),
            end = Offset(inset, size.height - radiusPx * 0.5f),
            strokeWidth = 1.dp.toPx()
        )

        // Bottom & right deep shadow bevel
        drawLine(
            color = BpmHardwareColors.BevelShadow,
            start = Offset(radiusPx * 0.5f, size.height - inset),
            end = Offset(size.width - radiusPx * 0.5f, size.height - inset),
            strokeWidth = 1.2.dp.toPx()
        )

        // Outer metallic border (with subtle active LED rim when playing/fading)
        drawRoundRect(
            color = activeAccent ?: borderColor,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(size.width - 1f, size.height - 1f),
            cornerRadius = cr,
            style = Stroke(width = if (activeAccent != null) 1.4.dp.toPx() else 1.dp.toPx())
        )
    }

/**
 * Recessed deep-navy BPM Studio Pro LCD cavity with inner drop shadow and metallic outer rim.
 */
fun Modifier.bpmRecessedLcd(
    cornerRadius: Dp = 4.dp,
    borderColor: Color = BpmHardwareColors.LcdBorderOuter
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawBehind {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)

        drawRoundRect(
            brush = Brush.verticalGradient(
                0.0f to BpmHardwareColors.LcdTop,
                0.55f to BpmHardwareColors.LcdBottom,
                1.0f to BpmHardwareColors.LcdTop
            ),
            cornerRadius = cr
        )

        // Inner top recessed shadow
        drawLine(
            color = BpmHardwareColors.LcdBorderInner,
            start = Offset(2f, 1.5f),
            end = Offset(size.width - 2f, 1.5f),
            strokeWidth = 2.dp.toPx()
        )
        // Bottom metallic catching light lip
        drawLine(
            color = BpmHardwareColors.BevelHighlight.copy(alpha = 0.35f),
            start = Offset(2f, size.height - 1f),
            end = Offset(size.width - 2f, size.height - 1f),
            strokeWidth = 1.dp.toPx()
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(size.width - 1f, size.height - 1f),
            cornerRadius = cr,
            style = Stroke(width = 1.dp.toPx())
        )
    }

/**
 * 3D Beveled hardware keycap used for BPM Studio Pro transport, pad, and mixer buttons.
 */
fun Modifier.bpmBeveledKeycap(
    topColor: Color,
    midColor: Color,
    bottomColor: Color,
    bevelHighlight: Color = BpmHardwareColors.BevelHighlightStrong,
    borderColor: Color = BpmHardwareColors.RimDark,
    cornerRadius: Dp = 4.dp,
    pressed: Boolean = false,
    enabled: Boolean = true
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawBehind {
        val r = cornerRadius.toPx()
        val cr = CornerRadius(r, r)
        val colors = when {
            !enabled -> listOf(BpmHardwareColors.KeyDisabledTop, BpmHardwareColors.KeyDisabledBottom)
            pressed -> listOf(bottomColor, midColor, topColor)
            else -> listOf(topColor, midColor, bottomColor)
        }
        drawRoundRect(
            brush = Brush.verticalGradient(colors),
            cornerRadius = cr
        )

        val bevel = 1.dp.toPx()
        val topBevel = if (!enabled) {
            BpmHardwareColors.BevelHighlight.copy(alpha = 0.14f)
        } else if (pressed) {
            BpmHardwareColors.BevelShadow
        } else {
            bevelHighlight
        }
        val botBevel = if (!enabled) {
            BpmHardwareColors.BevelShadow.copy(alpha = 0.55f)
        } else if (pressed) {
            bevelHighlight.copy(alpha = 0.35f)
        } else {
            BpmHardwareColors.BevelShadow
        }

        // Top & left highlight
        drawLine(
            color = topBevel,
            start = Offset(r * 0.4f, bevel),
            end = Offset(size.width - r * 0.4f, bevel),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = topBevel.copy(alpha = topBevel.alpha * 0.65f),
            start = Offset(bevel, r * 0.4f),
            end = Offset(bevel, size.height - r * 0.4f),
            strokeWidth = 1.dp.toPx()
        )
        // Bottom & right shadow
        drawLine(
            color = botBevel,
            start = Offset(r * 0.4f, size.height - bevel),
            end = Offset(size.width - r * 0.4f, size.height - bevel),
            strokeWidth = 1.2.dp.toPx()
        )
        drawLine(
            color = botBevel.copy(alpha = botBevel.alpha * 0.75f),
            start = Offset(size.width - bevel, r * 0.4f),
            end = Offset(size.width - bevel, size.height - r * 0.4f),
            strokeWidth = 1.dp.toPx()
        )

        drawRoundRect(
            color = borderColor,
            topLeft = Offset(0.5f, 0.5f),
            size = Size(size.width - 1f, size.height - 1f),
            cornerRadius = cr,
            style = Stroke(width = 1.dp.toPx())
        )
    }

/**
 * Round 3D metallic dome button matching BPM Studio Pro's iconic circular TIME / LOOP switches.
 */
fun Modifier.bpmMetallicSphere(
    active: Boolean,
    enabled: Boolean,
    accent: Color = BpmHardwareColors.LedAmber
): Modifier = this
    .clip(CircleShape)
    .drawBehind {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val highlightCenter = Offset(center.x - radius * 0.32f, center.y - radius * 0.32f)
        val colors = when {
            !enabled -> listOf(
                BpmHardwareColors.KeyDisabledTop,
                BpmHardwareColors.KeyDisabledBottom,
                BpmHardwareColors.RimDark
            )
            active -> listOf(
                accent.copy(alpha = 0.95f),
                BpmHardwareColors.SphereMid,
                BpmHardwareColors.SphereDark
            )
            else -> listOf(
                BpmHardwareColors.SphereSpecular,
                BpmHardwareColors.SphereMid,
                BpmHardwareColors.SphereDark
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = colors,
                center = highlightCenter,
                radius = radius * 1.45f
            ),
            radius = radius,
            center = center
        )
        drawCircle(
            color = if (active && enabled) accent else BpmHardwareColors.RimDark,
            radius = radius - 0.8.dp.toPx(),
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }

/**
 * Pure-Kotlin DSP display helpers for the authentic BPM Studio Pro Mixer & Equalizer modules.
 */
internal object BpmHardwareMath {
    /**
     * Converts a normalized linear fader value (0..1) into an authentic BPM Studio Pro dB readout.
     */
    fun linearVolumeToDbString(volume: Float, muted: Boolean = false): String {
        if (muted || !volume.isFinite() || volume <= 0.001f) return "-∞"
        val db = (20.0 * ln(volume.coerceIn(0.001f, 1f).toDouble()) / ln(10.0)).toFloat()
        return if (db > -0.05f) " 0.0" else String.format(Locale.US, "%+.1f", db)
    }

    /**
     * Evaluates the smooth 3-band graphic EQ curve response (in dB, clamped to -18..+14 dB)
     * across normalized log-frequency x in [0, 1] for the BPM Studio Pro Equalizer LCD.
     *
     * Bands map directly to the real JUCE 3-band EQ:
     * - LOW  centered at x = 0.16
     * - MID  centered at x = 0.50
     * - HIGH centered at x = 0.84
     */
    fun evaluateEqCurveDb(eq: DeckEqState, normalizedFreq: Float, eqEnabled: Boolean = true): Float {
        if (!eqEnabled) return 0f
        val x = normalizedFreq.coerceIn(0f, 1f)
        fun gaussian(center: Float, sigma: Float): Float {
            val d = (x - center) / sigma
            return exp(-0.5f * d * d)
        }
        val low = eq.lowDb * gaussian(0.16f, 0.22f)
        val mid = eq.midDb * gaussian(0.50f, 0.20f)
        val high = eq.highDb * gaussian(0.84f, 0.22f)
        return (eq.gainDb * 0.5f + low + mid + high).coerceIn(-18f, 14f)
    }

    /**
     * Honest OVER (clip warning) indicator for the BPM Studio Pro Equalizer LED.
     */
    fun isEqOverload(eq: DeckEqState, liveLevel: Float, eqEnabled: Boolean = true): Boolean {
        if (liveLevel.isFinite() && liveLevel >= 0.94f) return true
        if (!eqEnabled) return false
        val peakBand = maxOf(eq.lowDb, eq.midDb, eq.highDb, 0f)
        return (eq.gainDb + peakBand) >= 14f
    }

    /**
     * Sanitizes optional metadata strings so literal `"null"` strings from MediaMetadataRetriever
     * or JSON never appear in Deck LCDs, Playlists, or Library rows.
     */
    fun sanitizeMetadataText(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.equals("null", ignoreCase = true)) return null
        return trimmed
    }

    /**
     * Converts a dB value in [minDb, maxDb] to a normalized 0..1 vertical fader position.
     */
    fun dbToNormalized(db: Float, minDb: Float, maxDb: Float): Float {
        val span = (maxDb - minDb).coerceAtLeast(0.001f)
        return ((db - minDb) / span).coerceIn(0f, 1f)
    }

    /**
     * Converts a normalized 0..1 vertical fader position back to dB in [minDb, maxDb].
     */
    fun normalizedToDb(norm: Float, minDb: Float, maxDb: Float): Float {
        return (minDb + norm.coerceIn(0f, 1f) * (maxDb - minDb)).coerceIn(minDb, maxDb)
    }
}
