package com.pambilabs.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// The three families from the website, bundled so they work offline and nothing is fetched from a font service.
// Indian-language text falls back to the system fonts (Noto), which these families do not cover.

/** Display and headlines: Instrument Serif (it only has a regular weight, so styles using it stay at Normal). */
private val InstrumentSerif =
    FontFamily(
        Font(R.font.instrument_serif_regular, FontWeight.Normal),
        Font(R.font.instrument_serif_italic, FontWeight.Normal, FontStyle.Italic),
    )

/** Interface text: Inter Tight, one variable font file serving every weight. */
private val InterTight =
    FontFamily(
        interTightWeight(FontWeight.Light),
        interTightWeight(FontWeight.Normal),
        interTightWeight(FontWeight.Medium),
        interTightWeight(FontWeight.SemiBold),
        interTightWeight(FontWeight.Bold),
    )

private fun interTightWeight(weight: FontWeight) =
    Font(
        resId = R.font.inter_tight_variable,
        weight = weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
    )

/** Small status labels and tags: DM Mono. */
private val DmMono =
    FontFamily(
        Font(R.font.dm_mono_regular, FontWeight.Normal),
        Font(R.font.dm_mono_medium, FontWeight.Medium),
    )

private val Serif = TextStyle(fontFamily = InstrumentSerif, fontWeight = FontWeight.Normal, letterSpacing = (-0.01).em)
private val Sans = TextStyle(fontFamily = InterTight)

internal val PambiTypography =
    Typography(
        displayLarge = Serif.copy(fontSize = 57.sp, lineHeight = 62.sp),
        displayMedium = Serif.copy(fontSize = 45.sp, lineHeight = 50.sp),
        displaySmall = Serif.copy(fontSize = 36.sp, lineHeight = 42.sp),
        headlineLarge = Serif.copy(fontSize = 32.sp, lineHeight = 38.sp),
        headlineMedium = Serif.copy(fontSize = 28.sp, lineHeight = 34.sp),
        headlineSmall = Serif.copy(fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = Sans.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
        titleMedium = Sans.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = Sans.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = Sans.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
        bodyMedium = Sans.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
        bodySmall = Sans.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
        labelLarge = Sans.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        labelMedium = Sans.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
        // The website's small uppercase tag style. Callers pass the text through uppercase().
        labelSmall =
            TextStyle(
                fontFamily = DmMono,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.14.em,
            ),
    )
