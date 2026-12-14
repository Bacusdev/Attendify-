package com.attendify.pro.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B4FD8), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF), onPrimaryContainer = Color(0xFF0B1F5C),
    secondary = Color(0xFF00897B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDEFEA), onSecondaryContainer = Color(0xFF00332D),
    tertiary = Color(0xFFF59E0B), onTertiary = Color(0xFF3A2500),
    tertiaryContainer = Color(0xFFFFE9BF),
    background = Color(0xFFF4F7FF), onBackground = Color(0xFF12172B),
    surface = Color(0xFFF4F7FF), onSurface = Color(0xFF12172B),
    surfaceVariant = Color(0xFFE3E9FA),
    surfaceContainer = Color(0xFFEAF0FF), surfaceContainerHighest = Color(0xFFDCE6FF),
    error = Color(0xFFD32F2F)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FB0FF), onPrimary = Color(0xFF0B1F5C),
    primaryContainer = Color(0xFF1B3A9E), onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFF4DD0C1), onSecondary = Color(0xFF00332D),
    secondaryContainer = Color(0xFF00574E),
    tertiary = Color(0xFFFFC857),
    background = Color(0xFF0E1324), onBackground = Color(0xFFE6EAFB),
    surface = Color(0xFF0E1324), onSurface = Color(0xFFE6EAFB),
    surfaceContainer = Color(0xFF161D36), surfaceContainerHighest = Color(0xFF1F2A52),
    error = Color(0xFFFF8A80)
)

@Composable
fun AttendifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}