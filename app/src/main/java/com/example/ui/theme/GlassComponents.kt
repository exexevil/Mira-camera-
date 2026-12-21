package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Translucent optical glass panel with subtle top highlight rim.
 * Avoids heavy RenderEffect blur on older/mid-range chipsets (e.g. realme C31)
 * while maintaining crisp glassmorphic depth over live camera feeds.
 */
@Composable
fun MiraGlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    backgroundColor: Color = MiraGlassDark,
    borderColor: Color = MiraGlassBorder,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val rimBrush = remember(borderColor) {
        Brush.verticalGradient(
            colors = listOf(
                borderColor,
                borderColor.copy(alpha = borderColor.alpha * 0.45f),
            )
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor, shape)
            .border(width = 0.75.dp, brush = rimBrush, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun MiraGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    containerColor: Color = MiraGlassDark,
    visualSize: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    tag: String? = null,
) {
    val resolvedTint = when {
        !enabled -> MiraTextMuted.copy(alpha = 0.45f)
        tint != null -> tint
        selected -> MiraAmberBright
        else -> MiraTextPrimary
    }
    val bg = when {
        selected -> MiraAmberContainer.copy(alpha = 0.9f)
        else -> containerColor
    }
    val border = when {
        selected -> MiraAmber.copy(alpha = 0.7f)
        else -> MiraGlassBorderSubtle
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp, color = MiraAmberBright),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(CircleShape)
                .background(bg, CircleShape)
                .border(0.75.dp, border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun MiraPillBadge(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accentColor: Color = MiraAmber,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(50)
    val bg = if (selected) accentColor.copy(alpha = 0.2f) else MiraGlassDark
    val border = if (selected) accentColor.copy(alpha = 0.75f) else MiraGlassBorderSubtle
    val textColor = if (selected) MiraAmberBright else MiraTextPrimary

    Box(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clip(shape)
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(bg, shape)
            .border(0.75.dp, border, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
fun MiraOpticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = MiraAmberBright,
            activeTrackColor = MiraAmber,
            inactiveTrackColor = MiraGlassLight,
            disabledThumbColor = MiraTextMuted,
            disabledActiveTrackColor = MiraTextMuted.copy(alpha = 0.4f),
            disabledInactiveTrackColor = MiraGlassBorderSubtle,
        ),
    )
}
