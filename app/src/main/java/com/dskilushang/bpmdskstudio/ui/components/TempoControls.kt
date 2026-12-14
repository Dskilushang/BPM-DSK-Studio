package com.dskilushang.bpmdskstudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import com.dskilushang.bpmdskstudio.ui.theme.bpmBeveledKeycap

enum class TempoButtonStyle {
    PRIMARY,
    SECONDARY,
    PILL
}

/**
 * 3D Beveled Silver/Titanium hardware button matching ALCATECH BPM Studio Pro keycaps.
 */
@Composable
fun TempoActionButton(
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TempoButtonStyle = TempoButtonStyle.SECONDARY,
    icon: ImageVector? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    height: Dp? = null,
    fontSize: TextUnit? = null,
    horizontalPadding: Dp? = null,
    iconSize: Dp? = null
) {
    val metrics = LocalConsoleMetrics.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val resolvedHeight = height ?: when (style) {
        TempoButtonStyle.PRIMARY -> metrics.primaryTransportHeightDp.dp
        TempoButtonStyle.SECONDARY -> metrics.secondaryActionHeightDp.dp
        TempoButtonStyle.PILL -> metrics.pillButtonHeightDp.dp
    }
    val resolvedFontSize = fontSize ?: when (style) {
        TempoButtonStyle.PRIMARY -> metrics.labelFontSp.sp
        TempoButtonStyle.SECONDARY -> metrics.labelFontSp.sp
        TempoButtonStyle.PILL -> metrics.microFontSp.sp
    }
    val resolvedPadH = horizontalPadding ?: TempoDecksSpacing.Sm
    val resolvedIconSize = iconSize ?: if (style == TempoButtonStyle.PILL) 11.dp else 13.dp
    val corner = if (style == TempoButtonStyle.PILL) 3.dp else 4.dp

    val topC = when {
        !enabled -> BpmHardwareColors.KeyDisabledTop
        active -> lerp(BpmHardwareColors.KeySilverTop, accent, 0.36f)
        style == TempoButtonStyle.PRIMARY -> lerp(BpmHardwareColors.KeySilverTop, accent, 0.24f)
        else -> BpmHardwareColors.KeySilverTop
    }
    val midC = when {
        !enabled -> BpmHardwareColors.KeyDisabledTop
        active -> lerp(BpmHardwareColors.KeySilverMid, accent, 0.28f)
        style == TempoButtonStyle.PRIMARY -> lerp(BpmHardwareColors.KeySilverMid, accent, 0.18f)
        else -> BpmHardwareColors.KeySilverMid
    }
    val botC = when {
        !enabled -> BpmHardwareColors.KeyDisabledBottom
        active -> lerp(BpmHardwareColors.KeySilverBottom, accent, 0.22f)
        else -> BpmHardwareColors.KeySilverBottom
    }
    val border = when {
        !enabled -> BpmHardwareColors.RimDark
        pressed || active -> accent
        style == TempoButtonStyle.PRIMARY -> accent.copy(alpha = 0.72f)
        else -> BpmHardwareColors.RimDark
    }
    val contentColor = when {
        !enabled -> BpmHardwareColors.SilkscreenDisabled
        active || pressed -> accent
        style == TempoButtonStyle.PRIMARY -> Color.White
        else -> BpmHardwareColors.SilkscreenText
    }

    Row(
        modifier = modifier
            .height(resolvedHeight)
            .bpmBeveledKeycap(
                topColor = topC,
                midColor = midC,
                bottomColor = botC,
                bevelHighlight = if (active) accent.copy(alpha = 0.65f) else BpmHardwareColors.BevelHighlight,
                borderColor = border,
                cornerRadius = corner,
                pressed = pressed,
                enabled = enabled
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = resolvedPadH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(resolvedIconSize)
            )
        }
        if (label.isNotEmpty()) {
            Text(
                text = label,
                color = contentColor,
                fontSize = resolvedFontSize,
                fontWeight = if (style == TempoButtonStyle.PRIMARY || active) FontWeight.Black else FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Square 3D metallic hardware icon button for compact studio toolbars.
 */
@Composable
fun TempoIconButton(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    size: Dp? = null,
    iconSize: Dp = 13.dp
) {
    val metrics = LocalConsoleMetrics.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val resolvedSize = size ?: metrics.pillButtonHeightDp.dp

    val topC = if (active && enabled) lerp(BpmHardwareColors.KeySilverTop, accent, 0.34f) else BpmHardwareColors.KeySilverTop
    val midC = if (active && enabled) lerp(BpmHardwareColors.KeySilverMid, accent, 0.25f) else BpmHardwareColors.KeySilverMid
    val botC = if (active && enabled) lerp(BpmHardwareColors.KeySilverBottom, accent, 0.20f) else BpmHardwareColors.KeySilverBottom
    val border = if (!enabled) BpmHardwareColors.RimDark else if (pressed || active) accent else BpmHardwareColors.RimDark
    val tint = when {
        !enabled -> BpmHardwareColors.SilkscreenDisabled
        active || pressed -> accent
        else -> accent.copy(alpha = 0.92f)
    }

    Box(
        modifier = modifier
            .size(resolvedSize)
            .bpmBeveledKeycap(
                topColor = topC,
                midColor = midC,
                bottomColor = botC,
                borderColor = border,
                cornerRadius = 3.dp,
                pressed = pressed,
                enabled = enabled
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Recessed metallic status pill with functional hardware LED.
 */
@Composable
fun TempoStatusBadge(
    label: String,
    accent: Color,
    active: Boolean,
    showLed: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    val borderColor = if (active) accent.copy(alpha = 0.85f) else BpmHardwareColors.RimSilver.copy(alpha = 0.55f)
    val bgColor = if (active) BpmHardwareColors.LcdBottom else BpmHardwareColors.GrooveBg
    val textColor = if (active) accent else BpmHardwareColors.SilkscreenSubtle

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(3.dp))
            .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }
            .padding(horizontal = TempoDecksSpacing.Sm, vertical = TempoDecksSpacing.Xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
    ) {
        if (showLed) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (active) accent else BpmHardwareColors.LedOff)
                    .border(0.6.dp, BpmHardwareColors.RimDark, CircleShape)
            )
        }
        Text(
            text = label,
            color = textColor,
            fontSize = metrics.microFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Recessed dark milled channel housing segmented mode buttons cleanly.
 */
@Composable
fun TempoSegmentedRail(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(BpmHardwareColors.GrooveBg)
            .border(1.dp, BpmHardwareColors.RimSilver.copy(alpha = 0.55f), RoundedCornerShape(TempoDecksRadii.Xs))
            .padding(TempoDecksSpacing.Xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xxs),
        content = content
    )
}
