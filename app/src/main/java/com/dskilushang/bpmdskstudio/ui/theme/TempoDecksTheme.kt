package com.dskilushang.bpmdskstudio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Official Tempo Decks color system for BPM-DSK Studio Pro.
 *
 * Protected core tokens are preserved verbatim:
 * - ConsoleBg:    #0D1117
 * - PanelSurface: #161C24
 * - PanelElevated:#1E2631
 * - PanelBorder:  #2D3846
 * - DeckAAccent:  #FFC247
 * - DeckBAccent:  #42D6C5
 * - SuccessAccent:#2ECC71
 * - DangerAccent: #FF6B6B
 */
object TempoDecksColors {
    // Core protected surfaces & accents
    val ConsoleBg = Color(0xFF0D1117)
    val PanelSurface = Color(0xFF161C24)
    val PanelElevated = Color(0xFF1E2631)
    val PanelBorder = Color(0xFF2D3846)
    val DeckAAccent = Color(0xFFFFC247)
    val DeckBAccent = Color(0xFF42D6C5)
    val SuccessAccent = Color(0xFF2ECC71)
    val DangerAccent = Color(0xFFFF6B6B)

    // Derived functional surfaces (strictly within the Tempo Decks dark slate palette)
    val LcdBg = Color(0xFF0A0E14)
    val LcdBorder = Color(0xFF232D3B)
    val TrackRailBg = Color(0xFF0A0D12)
    val ControlIdleBg = Color(0xFF212B37)
    val ControlPressedBg = Color(0xFF293545)
    val ControlDisabledBg = Color(0xFF1A212B)
    val ControlDisabledBorder = Color(0xFF26303D)
    val FaderCapBg = Color(0xFF2F3A4B)
    val FaderTick = Color(0xFF334152)
    val CenterDetent = Color(0xFF475769)
    val VuSegmentIdle = Color(0xFF1D2632)
    val RowAltBg = Color(0xFF19202A)
    val UnavailableRowBg = Color(0xFF281A1E)

    // Pad semantic surfaces
    val PadEmptyBg = Color(0xFF121820)
    val PadReadyBg = Color(0xFF182834)
    val PadPlayingBg = Color(0xFF153827)
    val PadLoadingBg = Color(0xFF2B2415)
    val PadUnavailableBg = Color(0xFF2E171C)

    // Typography contrast ramp
    val TextPrimary = Color(0xFFF3F6F8)
    val TextSecondary = Color(0xFFD5E1EC)
    val TextMuted = Color(0xFFB8C5D4)
    val TextSubtle = Color(0xFF9FB0C2)
    val TextHint = Color(0xFF7D8FA3)
    val TextDisabled = Color(0xFF5A6878)
    val TextUnavailable = Color(0xFFFFB4B4)

    // Hex constants for deterministic verification tests
    const val HEX_CONSOLE_BG = 0xFF0D1117L
    const val HEX_PANEL_SURFACE = 0xFF161C24L
    const val HEX_PANEL_ELEVATED = 0xFF1E2631L
    const val HEX_PANEL_BORDER = 0xFF2D3846L
    const val HEX_DECK_A = 0xFFFFC247L
    const val HEX_DECK_B = 0xFF42D6C5L
    const val HEX_SUCCESS = 0xFF2ECC71L
    const val HEX_DANGER = 0xFFFF6B6BL
}

object TempoDecksRadii {
    val Xs = 4.dp
    val Sm = 6.dp
    val Md = 8.dp
    val Lg = 10.dp
    val Xl = 12.dp
}

object TempoDecksSpacing {
    val Xxs = 2.dp
    val Xs = 4.dp
    val Sm = 6.dp
    val Md = 8.dp
    val Lg = 12.dp
    val Xl = 16.dp
}

val LocalConsoleMetrics = staticCompositionLocalOf<ConsoleResponsiveMetrics> {
    ConsoleResponsiveCalculator.calculate(
        widthDp = ConsoleResponsiveCalculator.REFERENCE_COMPACT_WIDTH_DP,
        heightDp = ConsoleResponsiveCalculator.REFERENCE_COMPACT_HEIGHT_DP
    )
}

private val TempoDecksDarkColorScheme = darkColorScheme(
    primary = TempoDecksColors.DeckAAccent,
    secondary = TempoDecksColors.DeckBAccent,
    tertiary = TempoDecksColors.SuccessAccent,
    error = TempoDecksColors.DangerAccent,
    background = TempoDecksColors.ConsoleBg,
    surface = TempoDecksColors.PanelSurface,
    surfaceVariant = TempoDecksColors.PanelElevated,
    outline = TempoDecksColors.PanelBorder,
    onBackground = TempoDecksColors.TextPrimary,
    onSurface = TempoDecksColors.TextPrimary,
    onSurfaceVariant = TempoDecksColors.TextMuted
)

@Composable
fun TempoDecksTheme(
    metrics: ConsoleResponsiveMetrics = LocalConsoleMetrics.current,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalConsoleMetrics provides metrics) {
        MaterialTheme(
            colorScheme = TempoDecksDarkColorScheme,
            content = content
        )
    }
}
