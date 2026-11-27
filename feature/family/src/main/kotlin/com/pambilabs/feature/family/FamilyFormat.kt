package com.pambilabs.feature.family

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Family times are India times (the backend's digest_time is Asia/Kolkata). */
val INDIA: ZoneId = ZoneId.of("Asia/Kolkata")

/** "8:15 pm" in the app's language. */
@Composable
fun rememberClockFormat(zone: ZoneId = INDIA): (Instant) -> String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale, zone) {
        val f = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).withZone(zone)
        val format: (Instant) -> String = { instant -> f.format(instant) }
        format
    }
}

/** "28 Nov 2026, 8:15 pm" in the app's language. */
@Composable
fun rememberDateTimeFormat(zone: ZoneId = INDIA): (Instant) -> String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale, zone) {
        val f =
            DateTimeFormatter
                .ofLocalizedDateTime(
                    FormatStyle.MEDIUM,
                    FormatStyle.SHORT,
                ).withLocale(locale)
                .withZone(zone)
        val format: (Instant) -> String = { instant -> f.format(instant) }
        format
    }
}

/** "28 Nov 2026" in the app's language. */
@Composable
fun rememberDateFormat(zone: ZoneId = INDIA): (Instant) -> String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale, zone) {
        val f = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zone)
        val format: (Instant) -> String = { instant -> f.format(instant) }
        format
    }
}
