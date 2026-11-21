package com.pambilabs.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The brand palette, taken from the website's theme tokens (PambiLabs-Web `src/index.css`).
 * Keep the first seven values in step with the website; the rest are derived for contrast.
 */
object PambiPalette {
    val Obsidian = Color(0xFF050505)
    val Ink = Color(0xFF0B0B0C)
    val Bone = Color(0xFFECEAE4)
    val Paper = Color(0xFFF7F6F2)
    val Stone = Color(0xFFC3C2BD)
    val Signal = Color(0xFFFF4D1A)
    val Mute = Color(0xFF7D7C78)

    /**
     * The same orange, deepened for use on light backgrounds. The website's signal is only 2.8:1 on bone,
     * well under the 4.5:1 that text needs; this is 5.0:1 on bone and 6.0:1 for white text on top of it.
     */
    val SignalDeep = Color(0xFFB8330C)
}

// Contrast ratios (WCAG) behind the choices below:
//  dark : bone on obsidian 16.9, stone on cards 9.5+, signal on obsidian 6.1, ink on signal 5.9, mute outline 4.9
//  light: ink on bone 16.4, #55544F on bone 6.3 and on paper 7.0, SignalDeep on bone 5.0, outline #77766F on bone 3.8

/**
 * Dark scheme: obsidian canvas, bone text, signal orange as the single accent.
 * Neutral surfaces are near-black greys so cards read as raised without shadows.
 */
internal val PambiDarkColors: ColorScheme =
    darkColorScheme(
        primary = PambiPalette.Signal,
        onPrimary = PambiPalette.Ink,
        // The user's chat bubble: bone with ink text, the same inverse look as the website's main call to action.
        primaryContainer = PambiPalette.Bone,
        onPrimaryContainer = PambiPalette.Ink,
        inversePrimary = PambiPalette.SignalDeep,
        secondary = PambiPalette.Stone,
        onSecondary = PambiPalette.Ink,
        secondaryContainer = Color(0xFF1C1C1E),
        onSecondaryContainer = PambiPalette.Bone,
        tertiary = PambiPalette.Signal,
        onTertiary = PambiPalette.Ink,
        tertiaryContainer = Color(0xFF3B1409),
        onTertiaryContainer = Color(0xFFFFD8CC),
        background = PambiPalette.Obsidian,
        onBackground = PambiPalette.Bone,
        surface = PambiPalette.Obsidian,
        onSurface = PambiPalette.Bone,
        // Also the assistant's chat bubble and the filled cards.
        surfaceVariant = Color(0xFF1C1C1E),
        onSurfaceVariant = PambiPalette.Stone,
        surfaceTint = Color.Transparent,
        inverseSurface = PambiPalette.Bone,
        inverseOnSurface = PambiPalette.Ink,
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = PambiPalette.Mute,
        outlineVariant = Color(0xFF2A2A2C),
        scrim = Color.Black,
        surfaceBright = Color(0xFF242426),
        surfaceDim = PambiPalette.Obsidian,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0C0C0D),
        surfaceContainer = Color(0xFF111112),
        surfaceContainerHigh = Color(0xFF161617),
        surfaceContainerHighest = Color(0xFF1C1C1E),
    )

/**
 * Light scheme: bone canvas with paper cards, ink text, and the deepened signal orange.
 * The surface containers are deliberately not a strict light-to-dark ladder: cards, sheets and dialogs are
 * lighter than the canvas, as on the website, instead of darker as in the stock Material light scheme.
 */
internal val PambiLightColors: ColorScheme =
    lightColorScheme(
        primary = PambiPalette.SignalDeep,
        onPrimary = Color.White,
        // The user's chat bubble: ink with bone text.
        primaryContainer = PambiPalette.Ink,
        onPrimaryContainer = PambiPalette.Bone,
        inversePrimary = PambiPalette.Signal,
        secondary = Color(0xFF55544F),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFDFDDD6),
        onSecondaryContainer = PambiPalette.Ink,
        tertiary = PambiPalette.SignalDeep,
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFDCCF),
        onTertiaryContainer = Color(0xFF5A1A06),
        background = PambiPalette.Bone,
        onBackground = PambiPalette.Ink,
        surface = PambiPalette.Bone,
        onSurface = PambiPalette.Ink,
        // Also the assistant's chat bubble and the filled cards.
        surfaceVariant = PambiPalette.Paper,
        onSurfaceVariant = Color(0xFF55544F),
        surfaceTint = Color.Transparent,
        inverseSurface = PambiPalette.Ink,
        inverseOnSurface = PambiPalette.Bone,
        error = Color(0xFFBA1A1A),
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF77766F),
        outlineVariant = PambiPalette.Stone,
        scrim = Color.Black,
        surfaceBright = PambiPalette.Paper,
        surfaceDim = Color(0xFFDAD8D1),
        surfaceContainerLowest = Color.White,
        // One step off Paper on purpose: Material picks the text colour for a surface by matching its colour to a
        // role, and an exact match with surfaceVariant would give cards the grey secondary text colour.
        surfaceContainerLow = Color(0xFFF8F7F3),
        surfaceContainer = Color(0xFFF2F1EC),
        surfaceContainerHigh = Color(0xFFFBFAF7),
        surfaceContainerHighest = Color.White,
    )
