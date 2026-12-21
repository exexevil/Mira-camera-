package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorElevatedHighest = androidx.compose.ui.graphics.Color(0xFF2D323E)

private val MiraDarkColorScheme = darkColorScheme(
    primary = MiraAmber,
    onPrimary = MiraOnAmber,
    primaryContainer = MiraAmberContainer,
    onPrimaryContainer = MiraAmberBright,
    secondary = MiraTextSecondary,
    onSecondary = MiraObsidian,
    secondaryContainer = MiraElevatedSurface,
    onSecondaryContainer = MiraTextPrimary,
    tertiary = MiraInfoCyan,
    onTertiary = MiraObsidian,
    background = MiraGraphite,
    onBackground = MiraTextPrimary,
    surface = MiraSlateSurface,
    onSurface = MiraTextPrimary,
    surfaceVariant = MiraCardSurface,
    onSurfaceVariant = MiraTextSecondary,
    surfaceContainerLowest = MiraObsidian,
    surfaceContainerLow = MiraSlateSurface,
    surfaceContainer = MiraCardSurface,
    surfaceContainerHigh = MiraElevatedSurface,
    surfaceContainerHighest = ColorElevatedHighest,
    outline = MiraGlassBorder,
    outlineVariant = MiraHairline,
    error = MiraRecordRed,
    onError = MiraTextPrimary,
)

val MiraShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MiraTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = MiraDarkColorScheme,
        typography = MiraTypography,
        shapes = MiraShapes,
        content = content,
    )
}
