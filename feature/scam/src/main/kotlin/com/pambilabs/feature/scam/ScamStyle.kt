package com.pambilabs.feature.scam

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.scam.ScamVerdict
import java.util.Locale

// Scam Shield's own styling helpers. They live here (not in core/designsystem) so this surface can be polished
// on its own; promote them once a second feature needs the same thing.

/** True on a dark background. */
@Composable
internal fun isDarkBackground(): Boolean = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE

private const val DARK_LUMINANCE = 0.3f

/**
 * The colours of a verdict. Colour, icon and words go together: colour is never the only signal, and there is no
 * green "safe". [accent] is the icon and verdict word; [surface] is the soft tint behind the verdict (about 10%
 * of the accent over the background, so long text on it keeps its contrast).
 */
internal data class VerdictTone(
    val accent: Color,
    val surface: Color,
    val icon: ImageVector,
)

@Composable
internal fun toneOf(verdict: ScamVerdict): VerdictTone {
    val dark = isDarkBackground()
    val accent =
        when (verdict) {
            ScamVerdict.LikelyScam -> if (dark) DangerDark else DangerLight
            ScamVerdict.Suspicious -> if (dark) CautionDark else CautionLight
            ScamVerdict.NoSigns -> if (dark) NeutralDark else NeutralLight
        }
    val icon =
        when (verdict) {
            ScamVerdict.LikelyScam -> ScamIcons.Warning
            ScamVerdict.Suspicious -> ScamIcons.ShieldAlert
            ScamVerdict.NoSigns -> ScamIcons.Info
        }
    val surface = accent.copy(alpha = if (dark) 0.14f else 0.10f).compositeOver(MaterialTheme.colorScheme.background)
    return VerdictTone(accent = accent, surface = surface, icon = icon)
}

/** Amber, for "check this" notes. */
@Composable
internal fun cautionColor(): Color = if (isDarkBackground()) CautionDark else CautionLight

/** Red, for danger only (the 1930 call when money is lost). */
@Composable
internal fun dangerColor(): Color = if (isDarkBackground()) DangerDark else DangerLight

private val DangerLight = Color(0xFFB3261E)
private val DangerDark = Color(0xFFFF8A80)
private val CautionLight = Color(0xFF8A5A00)
private val CautionDark = Color(0xFFFFC857)
private val NeutralLight = Color(0xFF3E5A73)
private val NeutralDark = Color(0xFF9FB8CF)

/** A sentence-case section label in a muted colour. It is a heading for TalkBack. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() },
    )
}

/** An icon in a soft circle of its own colour, for leading elements. */
@Composable
internal fun SoftIcon(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** True when the user turned animations off ("Remove animations"); pulses and shimmers then stay still. */
@Composable
internal fun reduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** A soft ring that breathes behind a live element (the playing answer, the check in progress). */
@Composable
internal fun Modifier.pulse(
    color: Color,
    active: Boolean,
): Modifier {
    if (!active || reduceMotion()) return this
    val transition = rememberInfiniteTransition(label = "pulse")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "pulse-t",
    )
    return drawBehind {
        val radius = size.minDimension / 2f
        drawCircle(color = color.copy(alpha = PULSE_ALPHA * (1f - t)), radius = radius * (1f + PULSE_GROWTH * t))
    }
}

/** A light band that sweeps across a placeholder while the answer is on its way. */
@Composable
internal fun Modifier.shimmer(base: Color): Modifier {
    val still = reduceMotion()
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(SHIMMER_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer-x",
    )
    return drawBehind {
        drawRect(base)
        if (!still) {
            val w = size.width
            drawRect(
                Brush.linearGradient(
                    colors = listOf(Color.Transparent, Color.White.copy(alpha = SHIMMER_ALPHA), Color.Transparent),
                    start = Offset(w * (x - SHIMMER_BAND), 0f),
                    end = Offset(w * x, 0f),
                ),
            )
        }
    }
}

private const val PULSE_MS = 1400
private const val PULSE_ALPHA = 0.35f
private const val PULSE_GROWTH = 0.45f
private const val SHIMMER_MS = 1300
private const val SHIMMER_ALPHA = 0.18f
private const val SHIMMER_BAND = 0.6f

/**
 * Shows [content] with the app's own words (headings, buttons) in [languageTag], the language the answer came in,
 * so a Hindi answer never sits under English labels. Falls back to the app's language when there is no
 * translation.
 *
 * The answer is asked for in the app's own language, so this only differs when the backend answered in the
 * user's saved language. If that language's resources are not on the phone (an app-bundle split that was never
 * downloaded), Android falls back to the default strings: the labels are then English, never missing.
 */
@SuppressLint("AppBundleLocaleChanges")
@Composable
internal fun InLanguage(
    languageTag: String?,
    content: @Composable () -> Unit,
) {
    val config = LocalConfiguration.current
    val base = LocalContext.current
    val wanted = languageTag?.takeIf { it.isNotBlank() }?.let(Locale::forLanguageTag)
    if (wanted == null || wanted.language == config.locales[0].language) {
        content()
        return
    }
    val localized =
        remember(base, config, wanted) {
            val c = Configuration(config).apply { setLocale(wanted) }
            base.createConfigurationContext(c)
        }
    CompositionLocalProvider(
        LocalConfiguration provides localized.resources.configuration,
        LocalResources provides localized.resources,
    ) {
        content()
    }
}
