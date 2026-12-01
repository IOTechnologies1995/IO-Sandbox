package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CyberCyanDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = CyberBlack,
    primaryContainer = CyberCyanContainer,
    onPrimaryContainer = CyberCyanBright,
    secondary = CyberGrayLight,
    onSecondary = CyberBlack,
    secondaryContainer = CyberSurfaceHighest,
    onSecondaryContainer = CyberWhite,
    tertiary = CyberCyanDim,
    onTertiary = CyberBlack,
    tertiaryContainer = CyberSurfaceElevated,
    onTertiaryContainer = CyberCyanBright,
    background = CyberBlack,
    onBackground = CyberWhite,
    surface = CyberSurface,
    onSurface = CyberWhite,
    surfaceVariant = CyberSurfaceElevated,
    onSurfaceVariant = CyberGrayMedium,
    surfaceContainerLowest = CyberBlack,
    surfaceContainerLow = CyberVoid,
    surfaceContainer = CyberSurface,
    surfaceContainerHigh = CyberSurfaceElevated,
    surfaceContainerHighest = CyberSurfaceHighest,
    outline = CyberOutline,
    outlineVariant = CyberOutlineSubtle,
    error = StatusError,
    onError = CyberBlack,
    errorContainer = StatusErrorContainer,
    onErrorContainer = StatusError,
)

private val CyberShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun IoSandboxTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CyberCyanDarkColorScheme,
        typography = IoSandboxTypography,
        shapes = CyberShapes,
        content = content,
    )
}
