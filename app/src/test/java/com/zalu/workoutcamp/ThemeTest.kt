package com.zalu.workoutcamp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    @Test fun textColorPairsHaveReadableContrastInBothModes() {
        listOf(LightColors, DarkColors).forEach { colors ->
            val pairs = listOf(
                colors.onBackground to colors.background,
                colors.onSurface to colors.surface,
                colors.onSurface to colors.surfaceContainer,
                colors.onSurface to colors.surfaceContainerLowest,
                colors.onSurface to colors.surfaceContainerHighest,
                colors.onSurfaceVariant to colors.surfaceVariant,
                colors.primary to colors.background,
                colors.primary to colors.surfaceContainer,
                colors.onPrimary to colors.primary,
                colors.onPrimaryContainer to colors.primaryContainer,
                colors.onSecondary to colors.secondary,
                colors.onSecondaryContainer to colors.secondaryContainer,
                colors.onError to colors.error,
            )
            pairs.forEach { (foreground, background) ->
                assertTrue("Insufficient contrast: $foreground on $background", contrast(foreground, background) >= 4.5)
            }
        }
    }

    private fun contrast(first: Color, second: Color): Double {
        val a = first.luminance().toDouble()
        val b = second.luminance().toDouble()
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }
}
