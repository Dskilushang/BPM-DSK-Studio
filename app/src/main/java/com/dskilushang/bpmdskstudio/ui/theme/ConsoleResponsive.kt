package com.dskilushang.bpmdskstudio.ui.theme

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Responsive screen classification for Android landscape DJ consoles
 * (compact smartphones, large smartphones / foldables, and tablets).
 */
enum class ScreenTier {
    COMPACT_PHONE,
    LARGE_PHONE,
    TABLET
}

/**
 * Ergonomically justified layout and typography metrics computed from
 * the real usable viewport (after system bars and display cutouts).
 *
 * Pure Kotlin (no Android/Compose dependencies) so every breakpoint —
 * including the 640x360 dp compact reference — is verified by unit tests.
 */
data class ConsoleResponsiveMetrics(
    val tier: ScreenTier,
    val viewportWidthDp: Float,
    val viewportHeightDp: Float,
    val isCompact: Boolean,
    // Outer spacing & grid
    val outerHorizontalPaddingDp: Float,
    val outerVerticalPaddingDp: Float,
    val sectionGapDp: Float,
    val panelPaddingHorizontalDp: Float,
    val panelPaddingVerticalDp: Float,
    // Structural heights & weights
    val topBarHeightDp: Float,
    val upperConsoleWeightOpen: Float,
    val lowerWorkspaceWeightOpen: Float,
    val collapsedDockHeightDp: Float,
    // Horizontal console proportions
    val mixerWidthDp: Float,
    val estimatedDeckWidthDp: Float,
    // Accessible touch targets
    val primaryTransportHeightDp: Float,
    val secondaryActionHeightDp: Float,
    val pillButtonHeightDp: Float,
    val sliderHeightDp: Float,
    val eqSliderHeightDp: Float,
    val faderWidthDp: Float,
    val vuMeterWidthDp: Float,
    // Readable typography scale (minimum >= 9.5 sp everywhere)
    val microFontSp: Float,
    val labelFontSp: Float,
    val bodyFontSp: Float,
    val readoutFontSp: Float,
    val titleFontSp: Float,
    // Feature visibility decisions justified by space
    val showInlineMixerEq: Boolean,
    val showEngineVersionInTopBar: Boolean
) {
    /**
     * Total horizontal footprint of Deck A + Mixer + Deck B + gaps + outer margins.
     */
    fun totalUpperHorizontalDp(): Float =
        outerHorizontalPaddingDp * 2f + sectionGapDp * 2f + mixerWidthDp + estimatedDeckWidthDp * 2f

    /**
     * Available vertical height in dp for the upper console (Deck A | Mixer | Deck B),
     * accounting for whether the lower modular workspace is open or collapsed to its dock bar.
     */
    fun upperConsoleHeightDp(workspaceOpen: Boolean): Float {
        val inner = (viewportHeightDp - outerVerticalPaddingDp * 2f - topBarHeightDp - sectionGapDp * 2f)
            .coerceAtLeast(120f)
        return if (workspaceOpen) {
            inner * upperConsoleWeightOpen
        } else {
            (inner - collapsedDockHeightDp).coerceAtLeast(120f)
        }
    }

    /**
     * True when the upper console has enough vertical budget to display the authentic
     * BPM Studio Pro central stack simultaneously: SAMPLE PLAYER on top and CROSSFADE
     * directly below it (all tablets, and phones such as the Z2453 when the lower
     * workspace dock is collapsed).
     *
     * On height-constrained phone screens with the lower workspace open (e.g. Z2453
     * 800x360 dp / 760x336 dp), returns false so the center column switches to the
     * compact PADS / FADE / MIX / EQ selector while keeping MANUAL FADE + A->B / B->A
     * permanently accessible without overflow.
     */
    fun showSimultaneousSampleAndCrossfade(workspaceOpen: Boolean): Boolean =
        upperConsoleHeightDp(workspaceOpen) >= 250f
}

/**
 * Pure-Kotlin responsive layout calculator with graceful handling of
 * compact phones (640x360 dp reference, Z2453 800x360 dp Android 14),
 * intermediate sizes, and tablets.
 */
object ConsoleResponsiveCalculator {

    const val REFERENCE_COMPACT_WIDTH_DP = 640f
    const val REFERENCE_COMPACT_HEIGHT_DP = 360f
    const val REFERENCE_Z2453_WIDTH_DP = 800f
    const val REFERENCE_Z2453_HEIGHT_DP = 360f
    const val REFERENCE_Z2453_SAFE_WIDTH_DP = 760f
    const val REFERENCE_Z2453_SAFE_HEIGHT_DP = 336f
    const val MIN_READABLE_FONT_SP = 9.5f

    fun classify(widthDp: Float, heightDp: Float): ScreenTier {
        val safeW = widthDp.coerceAtLeast(320f)
        val safeH = heightDp.coerceAtLeast(240f)
        return when {
            safeW >= 900f && safeH >= 560f -> ScreenTier.TABLET
            safeW >= 740f && safeH >= 420f -> ScreenTier.LARGE_PHONE
            else -> ScreenTier.COMPACT_PHONE
        }
    }

    fun calculate(widthDp: Float, heightDp: Float): ConsoleResponsiveMetrics {
        val safeW = widthDp.coerceAtLeast(320f)
        val safeH = heightDp.coerceAtLeast(240f)
        val tier = classify(safeW, safeH)

        // Intermediate factor (0f at 640x360 compact phone, 1f at 1280x800 tablet)
        val widthFactor = ((safeW - 640f) / 640f).coerceIn(0f, 1f)
        val heightFactor = ((safeH - 360f) / 440f).coerceIn(0f, 1f)

        val outerH = when (tier) {
            ScreenTier.COMPACT_PHONE -> 6f
            ScreenTier.LARGE_PHONE -> 8f
            ScreenTier.TABLET -> 12f
        }
        val outerV = when (tier) {
            ScreenTier.COMPACT_PHONE -> 4f
            ScreenTier.LARGE_PHONE -> 6f
            ScreenTier.TABLET -> 10f
        }
        val gap = when (tier) {
            ScreenTier.COMPACT_PHONE -> 5f
            ScreenTier.LARGE_PHONE -> 7f
            ScreenTier.TABLET -> 10f
        }

        val usableW = (safeW - outerH * 2f - gap * 2f).coerceAtLeast(240f)
        // Proportional mixer width with strict min/max so decks never collapse on 640dp
        // and mixer never looks starved on 1280dp tablets.
        val mixerRatio = when (tier) {
            ScreenTier.COMPACT_PHONE -> if (safeW >= 740f) 0.305f else 0.335f
            ScreenTier.LARGE_PHONE -> 0.305f
            ScreenTier.TABLET -> 0.285f
        }
        val maxMixerForDecks = (usableW * 0.42f).coerceAtLeast(180f)
        val minMixer = if (usableW < 560f) 180f else 206f
        val mixerW = (usableW * mixerRatio).coerceIn(minMixer, minOf(340f, maxMixerForDecks)).roundToInt().toFloat()
        val deckW = ((usableW - mixerW) / 2f).coerceAtLeast(120f)

        val topBarH = when (tier) {
            ScreenTier.COMPACT_PHONE -> 28f
            ScreenTier.LARGE_PHONE -> 34f
            ScreenTier.TABLET -> 38f
        }

        val primaryTransportH = when (tier) {
            ScreenTier.COMPACT_PHONE -> (34f + heightFactor * 4f).coerceIn(34f, 38f)
            ScreenTier.LARGE_PHONE -> 40f
            ScreenTier.TABLET -> 46f
        }
        val secondaryActionH = when (tier) {
            ScreenTier.COMPACT_PHONE -> 28f
            ScreenTier.LARGE_PHONE -> 32f
            ScreenTier.TABLET -> 36f
        }
        val pillH = when (tier) {
            ScreenTier.COMPACT_PHONE -> 24f
            ScreenTier.LARGE_PHONE -> 28f
            ScreenTier.TABLET -> 32f
        }
        val sliderH = when (tier) {
            ScreenTier.COMPACT_PHONE -> 24f
            ScreenTier.LARGE_PHONE -> 28f
            ScreenTier.TABLET -> 32f
        }
        val eqSliderH = when (tier) {
            ScreenTier.COMPACT_PHONE -> 22f
            ScreenTier.LARGE_PHONE -> 24f
            ScreenTier.TABLET -> 26f
        }

        val showInlineEq = tier == ScreenTier.TABLET || (tier == ScreenTier.LARGE_PHONE && safeH >= 500f)

        return ConsoleResponsiveMetrics(
            tier = tier,
            viewportWidthDp = safeW,
            viewportHeightDp = safeH,
            isCompact = tier == ScreenTier.COMPACT_PHONE,
            outerHorizontalPaddingDp = outerH,
            outerVerticalPaddingDp = outerV,
            sectionGapDp = gap,
            panelPaddingHorizontalDp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 7f
                ScreenTier.LARGE_PHONE -> 9f
                ScreenTier.TABLET -> 12f
            },
            panelPaddingVerticalDp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 5f
                ScreenTier.LARGE_PHONE -> 7f
                ScreenTier.TABLET -> 9f
            },
            topBarHeightDp = topBarH,
            upperConsoleWeightOpen = when (tier) {
                ScreenTier.COMPACT_PHONE -> 0.60f
                ScreenTier.LARGE_PHONE -> 0.58f
                ScreenTier.TABLET -> 0.58f
            },
            lowerWorkspaceWeightOpen = when (tier) {
                ScreenTier.COMPACT_PHONE -> 0.40f
                ScreenTier.LARGE_PHONE -> 0.42f
                ScreenTier.TABLET -> 0.42f
            },
            collapsedDockHeightDp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 32f
                ScreenTier.LARGE_PHONE -> 36f
                ScreenTier.TABLET -> 40f
            },
            mixerWidthDp = mixerW,
            estimatedDeckWidthDp = deckW,
            primaryTransportHeightDp = primaryTransportH,
            secondaryActionHeightDp = secondaryActionH,
            pillButtonHeightDp = pillH,
            sliderHeightDp = sliderH,
            eqSliderHeightDp = eqSliderH,
            faderWidthDp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 28f
                ScreenTier.LARGE_PHONE -> 32f
                ScreenTier.TABLET -> 38f
            },
            vuMeterWidthDp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 8f
                ScreenTier.LARGE_PHONE -> 10f
                ScreenTier.TABLET -> 12f
            },
            microFontSp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 9.5f
                ScreenTier.LARGE_PHONE -> 10f
                ScreenTier.TABLET -> 11f
            },
            labelFontSp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 10f
                ScreenTier.LARGE_PHONE -> 11f
                ScreenTier.TABLET -> 12f
            },
            bodyFontSp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 11f
                ScreenTier.LARGE_PHONE -> 12f
                ScreenTier.TABLET -> 13f
            },
            readoutFontSp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 12f + widthFactor * 1f
                ScreenTier.LARGE_PHONE -> 14f
                ScreenTier.TABLET -> 16f
            },
            titleFontSp = when (tier) {
                ScreenTier.COMPACT_PHONE -> 12f
                ScreenTier.LARGE_PHONE -> 14f
                ScreenTier.TABLET -> 16f
            },
            showInlineMixerEq = showInlineEq,
            showEngineVersionInTopBar = safeW >= 860f
        )
    }
}

/**
 * Padding-aware touch-to-value mapping for DJ vertical faders and horizontal sliders.
 * Eliminates the visual offset between finger position and thumb cap near track ends.
 */
object SliderTouchMath {

    fun horizontalPositionToValue(
        xPx: Float,
        totalWidthPx: Float,
        padXPx: Float,
        rangeStart: Float,
        rangeEnd: Float
    ): Float {
        if (!xPx.isFinite() || !totalWidthPx.isFinite()) return rangeStart
        val safePad = padXPx.coerceAtLeast(0f)
        val usable = (totalWidthPx - safePad * 2f).coerceAtLeast(1f)
        val frac = ((xPx - safePad) / usable).coerceIn(0f, 1f)
        return rangeStart + frac * (rangeEnd - rangeStart)
    }

    fun verticalPositionToValue(
        yPx: Float,
        totalHeightPx: Float,
        padYPx: Float
    ): Float {
        if (!yPx.isFinite() || !totalHeightPx.isFinite()) return 0f
        val safePad = padYPx.coerceAtLeast(0f)
        val usable = (totalHeightPx - safePad * 2f).coerceAtLeast(1f)
        return (1f - (yPx - safePad) / usable).coerceIn(0f, 1f)
    }

    /**
     * Classifies crossfader cap zone: -1 = Deck A side, 0 = Center detent (+/-3%), +1 = Deck B side.
     */
    fun crossfaderZone(crossfader: Float, centerDeadband: Float = 0.03f): Int {
        val clamped = crossfader.coerceIn(0f, 1f)
        return when {
            abs(clamped - 0.5f) <= centerDeadband -> 0
            clamped < 0.5f -> -1
            else -> 1
        }
    }
}

/**
 * Pure-Kotlin VU meter peak-hold decay calculation.
 * Guarantees that when the audio level drops to silence (<= SILENCE_THRESHOLD),
 * the peak indicator resets cleanly to 0 instead of remaining frozen at its last value.
 */
object VuPeakDecayMath {
    const val SILENCE_THRESHOLD = 0.008f
    const val DECAY_STEP = 0.045f

    fun nextPeak(currentPeak: Float, incomingLevel: Float): Float {
        val safePeak = if (currentPeak.isFinite()) currentPeak.coerceIn(0f, 1f) else 0f
        val safeLevel = if (incomingLevel.isFinite()) incomingLevel.coerceIn(0f, 1f) else 0f
        if (safeLevel <= SILENCE_THRESHOLD) return 0f
        return if (safeLevel >= safePeak) {
            safeLevel
        } else {
            (safePeak - DECAY_STEP).coerceAtLeast(safeLevel)
        }
    }
}
