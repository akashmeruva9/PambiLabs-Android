package com.pambilabs.feature.chat.activity

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.pambilabs.core.data.chat.PickRule
import com.pambilabs.core.data.chat.SkipReason
import com.pambilabs.core.data.chat.StepAction
import com.pambilabs.core.data.chat.StepKind
import com.pambilabs.core.data.chat.TaskStep
import com.pambilabs.core.data.chat.WaitingFor
import com.pambilabs.feature.chat.R

/**
 * The line for a step, in the user's language, built only from the step's structured fields. The two free-text
 * fields are shown as they are: what Pambi searched the web for, and Pambi's own note.
 */
@Composable
@ReadOnlyComposable
internal fun stepText(step: TaskStep): String {
    val site = step.site?.let(::siteName)
    return when (step.kind) {
        StepKind.Plan -> {
            val n = step.sites.size
            if (n > 0) pluralStringResource(R.plurals.step_plan, n, n) else stringResource(R.string.step_plan_plain)
        }

        StepKind.Search -> {
            step.query?.let { stringResource(R.string.step_search, it) } ?: stringResource(R.string.step_search_plain)
        }

        StepKind.Open -> {
            site?.let { stringResource(R.string.step_open, it) } ?: stringResource(R.string.step_working_plain)
        }

        StepKind.Action -> {
            actionText(step.action, site)
        }

        StepKind.Option -> {
            optionText(step, site)
        }

        StepKind.Skip -> {
            skipText(step.reason, site)
        }

        StepKind.Decision -> {
            decisionText(step.rule, site)
        }

        StepKind.Thinking -> {
            step.text.orEmpty()
        }

        StepKind.Check -> {
            site?.let { stringResource(R.string.step_check, it) } ?: stringResource(R.string.step_check_plain)
        }

        StepKind.Wait -> {
            waitText(step.waiting)
        }

        StepKind.Done -> {
            stringResource(R.string.activity_done)
        }

        StepKind.Failed -> {
            // Stopped by the user is not an error.
            stringResource(if (step.reason == SkipReason.Cancelled) R.string.activity_stopped else R.string.step_failed)
        }

        StepKind.Form -> {
            stringResource(R.string.step_form)
        }

        StepKind.Receipt -> {
            stringResource(R.string.step_receipt)
        }

        StepKind.Unknown -> {
            site?.let { stringResource(R.string.step_action_other, it) } ?: stringResource(R.string.step_working_plain)
        }
    }
}

@Composable
@ReadOnlyComposable
private fun actionText(
    action: StepAction?,
    site: String?,
): String {
    if (site == null) return stringResource(R.string.step_working_plain)
    val res =
        when (action) {
            StepAction.SearchSite -> R.string.step_action_search_site
            StepAction.AddToCart -> R.string.step_action_add_to_cart
            StepAction.Fill -> R.string.step_action_fill
            StepAction.Select -> R.string.step_action_select
            StepAction.Login -> R.string.step_action_login
            StepAction.Read -> R.string.step_action_read
            StepAction.Other, null -> R.string.step_action_other
        }
    return stringResource(res, site)
}

@Composable
@ReadOnlyComposable
private fun optionText(
    step: TaskStep,
    site: String?,
): String {
    val place = site ?: return stringResource(R.string.step_working_plain)
    val price = step.price
    val eta = step.etaMinutes
    return when {
        price != null && eta != null -> stringResource(R.string.step_option_price_eta, price, minutes(eta), place)
        price != null -> stringResource(R.string.step_option_price, price, place)
        else -> stringResource(R.string.step_option_plain, place)
    }
}

@Composable
@ReadOnlyComposable
internal fun minutes(eta: Int): String = pluralStringResource(R.plurals.step_minutes, eta, eta)

@Composable
@ReadOnlyComposable
private fun skipText(
    reason: SkipReason?,
    site: String?,
): String {
    val place = site ?: return stringResource(R.string.step_working_plain)
    val res =
        when (reason) {
            SkipReason.Unavailable -> R.string.step_skip_unavailable
            SkipReason.Blocked -> R.string.step_skip_blocked
            SkipReason.LoginNeeded -> R.string.step_skip_login
            SkipReason.Cancelled, SkipReason.Other, null -> R.string.step_skip_other
        }
    return stringResource(res, place)
}

@Composable
@ReadOnlyComposable
private fun decisionText(
    rule: PickRule?,
    site: String?,
): String {
    val place = site ?: return stringResource(R.string.step_working_plain)
    val res =
        when (rule) {
            PickRule.Cheapest -> R.string.step_decision_cheapest
            PickRule.Fastest -> R.string.step_decision_fastest
            PickRule.Balanced -> R.string.step_decision_balanced
            PickRule.Other, null -> R.string.step_decision_plain
        }
    return stringResource(res, place)
}

@Composable
@ReadOnlyComposable
private fun waitText(waiting: WaitingFor?): String =
    stringResource(
        when (waiting) {
            WaitingFor.Question -> R.string.step_wait_question
            WaitingFor.Otp -> R.string.step_wait_otp
            WaitingFor.Approval -> R.string.step_wait_approval
            WaitingFor.Takeover -> R.string.step_wait_takeover
            WaitingFor.Other, null -> R.string.step_wait_other
        },
    )

@Composable
@ReadOnlyComposable
internal fun ruleText(rule: PickRule?): String =
    stringResource(
        when (rule) {
            PickRule.Cheapest -> R.string.rule_cheapest
            PickRule.Fastest -> R.string.rule_fastest
            PickRule.Balanced -> R.string.rule_balanced
            PickRule.Other, null -> R.string.rule_picked
        },
    )

@Composable
@ReadOnlyComposable
internal fun skipLabel(reason: SkipReason?): String =
    stringResource(
        when (reason) {
            SkipReason.Unavailable -> R.string.compare_skip_unavailable
            SkipReason.Blocked -> R.string.compare_skip_blocked
            SkipReason.LoginNeeded -> R.string.compare_skip_login
            SkipReason.Cancelled, SkipReason.Other, null -> R.string.compare_skip_other
        },
    )

/** "1m 12s", "42s", "1h 5m". */
@Composable
@ReadOnlyComposable
internal fun durationText(millis: Long): String {
    val total = (millis / MILLIS_PER_SECOND).coerceAtLeast(0)
    val hours = total / SECONDS_PER_HOUR
    val minutes = (total % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val seconds = total % SECONDS_PER_MINUTE
    return when {
        hours > 0 -> stringResource(R.string.activity_duration_hours, hours.toInt(), minutes.toInt())
        minutes > 0 && seconds == 0L -> stringResource(R.string.activity_duration_minutes_only, minutes.toInt())
        minutes > 0 -> stringResource(R.string.activity_duration_minutes, minutes.toInt(), seconds.toInt())
        else -> stringResource(R.string.activity_duration_seconds, seconds.toInt())
    }
}

/** "0:42" for a clock that is running. */
@Composable
@ReadOnlyComposable
internal fun clockText(millis: Long): String {
    val total = (millis / MILLIS_PER_SECOND).coerceAtLeast(0)
    return stringResource(
        R.string.activity_clock,
        (total / SECONDS_PER_MINUTE).toInt(),
        (total % SECONDS_PER_MINUTE).toInt(),
    )
}

private const val MILLIS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L

private val KNOWN_NAMES =
    mapOf(
        "blinkit" to "Blinkit",
        "zepto" to "Zepto",
        "zeptonow" to "Zepto",
        "swiggy" to "Swiggy",
        "zomato" to "Zomato",
        "bigbasket" to "BigBasket",
        "amazon" to "Amazon",
        "flipkart" to "Flipkart",
        "redbus" to "redBus",
        "irctc" to "IRCTC",
        "ixigo" to "ixigo",
        "makemytrip" to "MakeMyTrip",
        "goibibo" to "Goibibo",
        "uber" to "Uber",
        "olacabs" to "Ola",
        "rapido" to "Rapido",
        "bookmyshow" to "BookMyShow",
        "1mg" to "Tata 1mg",
        "pharmeasy" to "PharmEasy",
        "jiomart" to "JioMart",
        "dmart" to "DMart",
        "magicpin" to "magicpin",
        "myntra" to "Myntra",
        "nykaa" to "Nykaa",
    )

private val SUFFIXES = setOf("com", "in", "co", "net", "org", "io", "app", "online", "shop", "store")
private val PREFIXES = setOf("www", "m", "app")

/** "www.blinkit.com" is "Blinkit", "food.example.co.in" is "Example". A brand name, so not translated. */
internal fun siteName(site: String): String {
    val host =
        site
            .trim()
            .lowercase()
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore(':')
    val labels = host.split('.').filter { it.isNotEmpty() }.toMutableList()
    while (labels.size > 1 && labels.first() in PREFIXES) labels.removeAt(0)
    while (labels.size > 1 && labels.last() in SUFFIXES) labels.removeAt(labels.lastIndex)
    val name = labels.lastOrNull() ?: return site
    return KNOWN_NAMES[name] ?: name.replaceFirstChar { it.titlecase() }
}
