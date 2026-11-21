package com.pambilabs.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * App theme, built from the website's palette, fonts and corner radii.
 *
 * Dynamic colour (Android 12+ wallpaper colours) is deliberately not used: Pambi is a brand, and the
 * same colours should appear on every phone. Light and dark follow the system setting.
 */
@Composable
fun PambiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) PambiDarkColors else PambiLightColors,
        typography = PambiTypography,
        shapes = PambiShapes,
        content = content,
    )
}
