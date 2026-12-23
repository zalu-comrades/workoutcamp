package com.zalu.workoutcamp

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF785900),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0A0),
    onPrimaryContainer = Color(0xFF261900),
    secondary = Color(0xFF675C40),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0E0BD),
    onSecondaryContainer = Color(0xFF221B09),
    background = Color(0xFFF7F4ED),
    onBackground = Color(0xFF1E1B16),
    surface = Color(0xFFFFFAF1),
    onSurface = Color(0xFF1E1B16),
    surfaceVariant = Color(0xFFEDE2D1),
    onSurfaceVariant = Color(0xFF4E4639),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFF8EB),
    surfaceContainer = Color(0xFFF5EFE4),
    surfaceContainerHigh = Color(0xFFEFE9DD),
    surfaceContainerHighest = Color(0xFFE9E3D7),
)
internal val DarkColors = darkColorScheme(
    primary = Color(0xFFFFC426),
    onPrimary = Color(0xFF241A00),
    primaryContainer = Color(0xFF513B00),
    onPrimaryContainer = Color(0xFFFFE1A0),
    secondary = Color(0xFFD4C4A0),
    onSecondary = Color(0xFF39301B),
    secondaryContainer = Color(0xFF50462F),
    onSecondaryContainer = Color(0xFFF0E0BD),
    background = Color(0xFF10100F),
    onBackground = Color(0xFFF7F5EF),
    surface = Color(0xFF191919),
    onSurface = Color(0xFFF7F5EF),
    surfaceVariant = Color(0xFF30302D),
    onSurfaceVariant = Color(0xFFD1C9B9),
    surfaceContainerLowest = Color(0xFF0C0C0B),
    surfaceContainerLow = Color(0xFF151514),
    surfaceContainer = Color(0xFF1D1D1C),
    surfaceContainerHigh = Color(0xFF282827),
    surfaceContainerHighest = Color(0xFF333332),
)

@Composable
fun WorkoutcampTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) DarkColors else LightColors
    MaterialTheme(colorScheme = colors, content = content)
}
