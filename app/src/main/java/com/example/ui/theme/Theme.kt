package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RadhaDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = SpaceBlack,
    primaryContainer = ElevatedNavy,
    onPrimaryContainer = StarlightWhite,
    secondary = LuminousViolet,
    onSecondary = StarlightWhite,
    secondaryContainer = ColorTokens.VioletContainer,
    onSecondaryContainer = StarlightWhite,
    tertiary = ElectricBlue,
    onTertiary = StarlightWhite,
    background = SpaceBlack,
    onBackground = StarlightWhite,
    surface = DeepNavy,
    onSurface = StarlightWhite,
    surfaceVariant = MidnightNavy,
    onSurfaceVariant = SoftSlate,
    outline = GlassBorder,
    outlineVariant = ColorTokens.SubtleDivider,
    error = CoralError,
    onError = SpaceBlack,
    errorContainer = CoralErrorSurface,
    onErrorContainer = CoralError
)

private object ColorTokens {
    val VioletContainer = androidx.compose.ui.graphics.Color(0xFF1E1B4B)
    val SubtleDivider = androidx.compose.ui.graphics.Color(0xFF1B274B)
}

@Composable
fun RadhaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = RadhaDarkColorScheme,
        typography = RadhaTypography,
        content = content
    )
}
