package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DeadZoneColorScheme = darkColorScheme(
    primary = EmberAmber,
    onPrimary = AshBlack,
    primaryContainer = BunkerSurfaceElevated,
    onPrimaryContainer = EmberAmberLight,
    secondary = BiohazardGreen,
    onSecondary = AshBlack,
    secondaryContainer = BunkerSurface,
    onSecondaryContainer = TextPrimary,
    tertiary = ThirstCyan,
    error = BloodCrimson,
    background = AshBlack,
    onBackground = TextPrimary,
    surface = BunkerSlate,
    onSurface = TextPrimary,
    surfaceVariant = BunkerSurface,
    onSurfaceVariant = TextSecondary,
    outline = BorderOlive
)

@Composable
fun DeadZoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DeadZoneColorScheme,
        typography = Typography,
        content = content
    )
}
