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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing

enum class TempoButtonStyle {
    PRIMARY,
    SECONDARY,
    PILL
}

/**
 * Unified Tempo Decks button component with pressed feedback, optional vector icon,
 * accessible sizing, and consistent color hierarchy.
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
    val resolvedPadH = horizontalPadding ?: if (style == TempoButtonStyle.PILL) TempoDecksSpacing.Sm else TempoDecksSpacing.Sm
    val resolvedIconSize = iconSize ?: if (style == TempoButtonStyle.PILL) 11.dp else 13.dp
    val corner = if (style == TempoButtonStyle.PILL) TempoDecksRadii.Xs else TempoDecksRadii.Sm

    val bg = when {
        !enabled -> TempoDecksColors.ControlDisabledBg
        pressed -> accent.copy(alpha = 0.38f)
        active -> accent.copy(alpha = 0.28f)
        style == TempoButtonStyle.PRIMARY -> accent.copy(alpha = 0.16f)
        else -> TempoDecksColors.ControlIdleBg
    }
    val border = when {
        !enabled -> TempoDecksColors.ControlDisabledBorder
        pressed || active -> accent
        style == TempoButtonStyle.PRIMARY -> accent.copy(alpha = 0.55f)
        else -> TempoDecksColors.PanelBorder
    }
    val contentColor = when {
        !enabled -> TempoDecksColors.TextDisabled
        active || pressed || style == TempoButtonStyle.PRIMARY -> accent
        else -> TempoDecksColors.TextSecondary
    }

    Row(
        modifier = modifier
            .height(resolvedHeight)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .border(if (active || pressed) 1.5.dp else 1.dp, border, RoundedCornerShape(corner))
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
 * Square vector icon button with Tempo Decks pressed feedback for compact studio toolbars.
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

    val bg = when {
        !enabled -> TempoDecksColors.ControlDisabledBg
        pressed -> accent.copy(alpha = 0.36f)
        active -> accent.copy(alpha = 0.24f)
        else -> TempoDecksColors.ControlIdleBg
    }
    val border = when {
        !enabled -> TempoDecksColors.ControlDisabledBorder
        pressed || active -> accent
        else -> TempoDecksColors.PanelBorder
    }
    val tint = when {
        !enabled -> TempoDecksColors.TextDisabled
        active || pressed -> accent
        else -> accent.copy(alpha = 0.88f)
    }

    Box(
        modifier = modifier
            .size(resolvedSize)
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(TempoDecksRadii.Xs))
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
 * Compact status indicator with optional LED dot (used for Deck status, Audio OK, BPM/Format tags).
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
    val borderColor = if (active) accent else TempoDecksColors.PanelBorder
    val bgColor = if (active) accent.copy(alpha = 0.20f) else TempoDecksColors.PanelElevated
    val textColor = if (active) accent else TempoDecksColors.TextSubtle

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(TempoDecksRadii.Xs))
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
                    .background(if (active) accent else TempoDecksColors.TextDisabled)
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
 * Dark recessed rail grouping segmented mode tabs cleanly (Mixer tabs, Live/Edit switch, etc.).
 */
@Composable
fun TempoSegmentedRail(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(TempoDecksColors.LcdBg)
            .border(1.dp, TempoDecksColors.PanelBorder, RoundedCornerShape(TempoDecksRadii.Sm))
            .padding(TempoDecksSpacing.Xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xxs),
        content = content
    )
}
