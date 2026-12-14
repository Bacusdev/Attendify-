package com.attendify.pro.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Colors = darkColorScheme(
    primary = Color(0xFF3B82F6), onPrimary = Color.White,
    primaryContainer = Color(0xFF0F2347), onPrimaryContainer = Color(0xFFBFD7FF),
    secondary = Color(0xFF22C55E), onSecondary = Color(0xFF03150B),
    secondaryContainer = Color(0xFF0F3D26), onSecondaryContainer = Color(0xFF86EFAC),
    tertiary = Color(0xFFF59E0B), onTertiary = Color(0xFF2B1A00),
    background = Color(0xFF05070D), onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF05070D), onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF111A2E), onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainer = Color(0xFF0B1220), surfaceContainerHigh = Color(0xFF0F1830),
    surfaceContainerHighest = Color(0xFF111B33),
    outline = Color(0xFF2A3347), outlineVariant = Color(0xFF1E2638),
    error = Color(0xFFF87171), onError = Color(0xFF2B0000)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AttendifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, shapes = AppShapes, content = content)
}