package com.zalu.workoutcamp

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF00696F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF99F0F5),
    onPrimaryContainer = Color(0xFF002022),
    secondary = Color(0xFF496264),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8EA),
    onSecondaryContainer = Color(0xFF051F21),
    background = Color(0xFFF4FAFA),
    onBackground = Color(0xFF191C1D),
    surface = Color(0xFFF8FAFA),
    onSurface = Color(0xFF191C1D),
    surfaceVariant = Color(0xFFDCE4E4),
    onSurfaceVariant = Color(0xFF3F4849),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F6F6),
    surfaceContainer = Color(0xFFEBF0F0),
    surfaceContainerHigh = Color(0xFFE5EAEA),
    surfaceContainerHighest = Color(0xFFDFE5E5),
)
internal val DarkColors = darkColorScheme(
    primary = Color(0xFF45DBE4),
    onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF004F56),
    onPrimaryContainer = Color(0xFF99F0F5),
    secondary = Color(0xFFB1CBCC),
    onSecondary = Color(0xFF1C3435),
    secondaryContainer = Color(0xFF334B4D),
    onSecondaryContainer = Color(0xFFCCE8EA),
    background = Color(0xFF101415),
    onBackground = Color(0xFFE0E3E3),
    surface = Color(0xFF171D1E),
    onSurface = Color(0xFFE0E3E3),
    surfaceVariant = Color(0xFF3F4849),
    onSurfaceVariant = Color(0xFFBFC8C9),
    surfaceContainerLowest = Color(0xFF0C1112),
    surfaceContainerLow = Color(0xFF151B1C),
    surfaceContainer = Color(0xFF1D2324),
    surfaceContainerHigh = Color(0xFF272D2E),
    surfaceContainerHighest = Color(0xFF323839),
)

@Composable
fun WorkoutcampTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) DarkColors else LightColors
    MaterialTheme(colorScheme = colors, content = content)
}
