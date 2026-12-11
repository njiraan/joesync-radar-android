package com.joesync.radar.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ColorTextDark = Color(0xFF2A2112)

private val LightColors = lightColorScheme(
    primary = DeepGreen,
    onPrimary = LightSurface,
    primaryContainer = Lime,
    onPrimaryContainer = ColorTextDark,
    secondary = DeepGreen,
    onSecondary = LightSurface,
    secondaryContainer = SoftGreen,
    onSecondaryContainer = ColorTextDark,
    background = LightBackground,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    error = LightError
)

private val DarkColors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF211A0A),
    primaryContainer = Color(0xFF4A3817),
    onPrimaryContainer = Color(0xFFF6E2B7),
    secondary = Color(0xFFA88A4A),
    onSecondary = Color(0xFF211A0A),
    background = DarkBackground,
    onBackground = DarkText,
    surface = DarkSurface,
    onSurface = DarkText,
    error = DarkError
)

@Composable
fun JoeSyncRadarTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
