package com.pambilabs.feature.family

import com.pambilabs.core.data.family.AccessEntry
import com.pambilabs.core.data.family.AccessWhat
import com.pambilabs.core.data.family.AlertKind
import com.pambilabs.core.data.family.DigestItem
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.FamilyTaskState
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.ScamType
import com.pambilabs.core.data.family.TaskCategory
import java.time.Duration
import java.time.Instant

// Every sentence family screens show is built here from structured values and the app's own strings. Nothing the
// server sends is shown as a sentence, except a person's name, the owner's own goal (task_details only), a
// registrable domain and a checked amount.

/** The name to use for the other person on a link: what the caller calls them, their name, or "your parent". */
fun FamilyLink.displayName(fallback: String): String = label.ifBlank { other.name }.ifBlank { fallback }

fun FamilyError.message(): UiText =
    when (this) {
        FamilyError.Network -> {
            text(R.string.family_error_network)
        }

        FamilyError.SignedOut -> {
            text(R.string.family_error_signed_out)
        }

        FamilyError.NotFound -> {
            text(R.string.family_error_not_found)
        }

        FamilyError.OnlyOwner -> {
            text(R.string.family_error_only_owner)
        }

        FamilyError.OnlyHelper -> {
            text(R.string.family_error_only_helper)
        }

        FamilyError.BadSignature, FamilyError.SignatureRequired -> {
            text(R.string.family_error_bad_signature)
        }

        FamilyError.InvalidInvite -> {
            text(R.string.family_error_invalid_invite)
        }

        is FamilyError.TooManyAttempts -> {
            val minutes = retryAfterSeconds?.let { ((it + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE).toInt() }
            if (minutes != null && minutes > 0) {
                plural(R.plurals.family_error_too_many_attempts_minutes, minutes, minutes)
            } else {
                text(R.string.family_error_too_many_attempts)
            }
        }

        FamilyError.Self -> {
            text(R.string.family_error_self)
        }

        FamilyError.AlreadyLinked -> {
            text(R.string.family_error_already_linked)
        }

        FamilyError.TooManyLinks -> {
            text(R.string.family_error_too_many_links)
        }

        FamilyError.TooManyInvites -> {
            text(R.string.family_error_too_many_invites)
        }

        FamilyError.NoHelpers -> {
            text(R.string.family_error_no_helpers)
        }

        FamilyError.NotAllowedForSuggestions -> {
            text(R.string.family_error_not_allowed_for_suggestions)
        }

        FamilyError.TooManyPending -> {
            text(R.string.family_error_too_many_pending)
        }

        FamilyError.WrongState -> {
            text(R.string.family_error_wrong_state)
        }

        FamilyError.TooEarly -> {
            text(R.string.family_error_too_early)
        }

        FamilyError.AskedRecently -> {
            text(R.string.family_error_asked_recently)
        }

        FamilyError.AlreadyOn -> {
            text(R.string.family_error_already_on)
        }

        FamilyError.SpeechOff -> {
            text(R.string.family_error_speech_off)
        }

        FamilyError.Invalid -> {
            text(R.string.family_error_invalid)
        }

        FamilyError.Unknown -> {
            text(R.string.family_error_unknown)
        }
    }

private const val SECONDS_PER_MINUTE = 60L

/** What a scope lets [helper] see or do, in one plain line for the owner. Null for a scope the app cannot explain. */
fun scopeLine(
    scope: String,
    helper: String,
): UiText? =
    when (scope) {
        FamilyScopes.DIGEST -> text(R.string.family_scope_digest, helper)
        FamilyScopes.ALERTS_SCAM -> text(R.string.family_scope_alerts_scam, helper)
        FamilyScopes.ALERTS_TASK_FAILED -> text(R.string.family_scope_alerts_task_failed, helper)
        FamilyScopes.ALERTS_HELP -> text(R.string.family_scope_alerts_help, helper)
        FamilyScopes.SUGGEST -> text(R.string.family_scope_suggest, helper)
        FamilyScopes.TASK_DETAILS -> text(R.string.family_scope_task_details, helper)
        FamilyScopes.INACTIVITY -> text(R.string.family_scope_inactivity, helper)
        FamilyScopes.SHARE_ADDRESSES -> text(R.string.family_scope_share_addresses, helper)
        FamilyScopes.SOS -> text(R.string.family_scope_sos, helper)
        else -> null
    }

/**
 * A scope as one checklist row for the owner: a short [title] and one plain [detail] line about [helper]. Null for a
 * scope the app cannot explain.
 */
data class ScopeItem(
    val title: UiText,
    val detail: UiText,
)

fun scopeItem(
    scope: String,
    helper: String,
): ScopeItem? =
    when (scope) {
        FamilyScopes.DIGEST -> {
            ScopeItem(text(R.string.scope_digest_title), text(R.string.scope_digest_detail))
        }

        FamilyScopes.ALERTS_SCAM -> {
            ScopeItem(text(R.string.scope_scam_title), text(R.string.scope_scam_detail))
        }

        FamilyScopes.ALERTS_TASK_FAILED -> {
            ScopeItem(text(R.string.scope_failed_title), text(R.string.scope_failed_detail))
        }

        FamilyScopes.ALERTS_HELP -> {
            ScopeItem(text(R.string.scope_help_title), text(R.string.scope_help_detail, helper))
        }

        FamilyScopes.SUGGEST -> {
            ScopeItem(text(R.string.scope_suggest_title), text(R.string.scope_suggest_detail))
        }

        FamilyScopes.TASK_DETAILS -> {
            ScopeItem(text(R.string.scope_details_title), text(R.string.scope_details_detail))
        }

        FamilyScopes.INACTIVITY -> {
            ScopeItem(text(R.string.scope_inactivity_title), text(R.string.scope_inactivity_detail))
        }

        FamilyScopes.SHARE_ADDRESSES -> {
            ScopeItem(text(R.string.scope_addresses_title), text(R.string.scope_addresses_detail))
        }

        FamilyScopes.SOS -> {
            ScopeItem(text(R.string.scope_sos_title), text(R.string.link_scope_always))
        }

        else -> {
            null
        }
    }

/** The same scope as the helper reads it ("What Papa shares with you"). */
fun scopeLineForHelper(
    scope: String,
    parent: String,
): UiText? =
    when (scope) {
        FamilyScopes.DIGEST -> text(R.string.family_share_digest, parent)
        FamilyScopes.ALERTS_SCAM -> text(R.string.family_share_alerts_scam, parent)
        FamilyScopes.ALERTS_TASK_FAILED -> text(R.string.family_share_alerts_task_failed, parent)
        FamilyScopes.ALERTS_HELP -> text(R.string.family_share_alerts_help, parent)
        FamilyScopes.SUGGEST -> text(R.string.family_share_suggest, parent)
        FamilyScopes.TASK_DETAILS -> text(R.string.family_share_task_details, parent)
        FamilyScopes.INACTIVITY -> text(R.string.family_share_inactivity, parent)
        FamilyScopes.SOS -> text(R.string.family_share_sos, parent)
        else -> null
    }

/** A one-line summary of what a helper sees, for the "Riya helps you · sees your daily summary" line. */
fun seesSummary(scopes: Set<String>): UiText =
    when {
        FamilyScopes.DIGEST in scopes -> text(R.string.family_sees_digest)
        scopes.any { it.startsWith("alerts.") } -> text(R.string.family_sees_alerts)
        else -> text(R.string.family_sees_sos_only)
    }

fun TaskCategory.noun(): UiText =
    text(
        when (this) {
            TaskCategory.Bill -> R.string.family_category_bill
            TaskCategory.Recharge -> R.string.family_category_recharge
            TaskCategory.Groceries -> R.string.family_category_groceries
            TaskCategory.Pharmacy -> R.string.family_category_pharmacy
            TaskCategory.RestaurantFood -> R.string.family_category_restaurant_food
            TaskCategory.Shopping -> R.string.family_category_shopping
            TaskCategory.Travel -> R.string.family_category_travel
            TaskCategory.Tickets -> R.string.family_category_tickets
            TaskCategory.Appointment -> R.string.family_category_appointment
            TaskCategory.Other -> R.string.family_category_other
        },
    )

/** What state a task is in, for the helper, about [parent]. */
fun taskStatePhrase(
    state: FamilyTaskState,
    parent: String,
    since: String?,
): UiText =
    when (state) {
        FamilyTaskState.Succeeded -> {
            text(R.string.family_task_done)
        }

        FamilyTaskState.Failed -> {
            text(R.string.family_task_failed)
        }

        FamilyTaskState.Cancelled -> {
            text(R.string.family_task_cancelled)
        }

        FamilyTaskState.Running -> {
            text(R.string.family_task_running)
        }

        FamilyTaskState.WaitingApproval -> {
            if (since != null) {
                text(R.string.family_task_waiting_approval_since, parent, since)
            } else {
                text(R.string.family_task_waiting_approval, parent)
            }
        }

        FamilyTaskState.WaitingUser -> {
            if (since != null) {
                text(R.string.family_task_waiting_user_since, parent, since)
            } else {
                text(R.string.family_task_waiting_user, parent)
            }
        }

        FamilyTaskState.Unknown -> {
            text(R.string.family_task_unknown)
        }
    }

enum class LineTone { Calm, Good, Attention, Warning }

/** One digest line as the helper sees it. */
data class DigestLine(
    val title: UiText,
    val detail: UiText?,
    val tone: LineTone,
    val tags: List<UiText> = emptyList(),
    /** With task_details: the owner's own words and where and how much, shown as quoted data. */
    val goal: String? = null,
    val siteAndTotal: String? = null,
)

/** Turns one digest item into a line. [formatTime] writes a time in the helper's language (Asia/Kolkata). */
fun digestLine(
    item: DigestItem,
    parent: String,
    formatTime: (Instant) -> String,
): DigestLine =
    when (item) {
        is DigestItem.Task -> {
            val waiting = item.state == FamilyTaskState.WaitingApproval || item.state == FamilyTaskState.WaitingUser
            DigestLine(
                title = item.category.noun(),
                detail = taskStatePhrase(item.state, parent, item.since?.let(formatTime)),
                tone =
                    when (item.state) {
                        FamilyTaskState.Succeeded -> LineTone.Good
                        FamilyTaskState.Failed -> LineTone.Warning
                        else -> if (waiting) LineTone.Attention else LineTone.Calm
                    },
                tags =
                    buildList {
                        if (item.routine) add(text(R.string.family_tag_routine))
                        if (item.suggestedByYou) add(text(R.string.family_tag_suggested_by_you))
                    },
                goal = item.goal,
                siteAndTotal = listOfNotNull(item.site, item.total).joinToString(" · ").ifEmpty { null },
            )
        }

        is DigestItem.Scam -> {
            DigestLine(
                title = plural(scamPlural(item.type), item.count, item.count),
                detail = text(R.string.family_scam_detail, parent),
                tone = LineTone.Warning,
            )
        }

        is DigestItem.Help -> {
            DigestLine(
                title = plural(R.plurals.family_digest_help, item.count, parent, item.count),
                detail =
                    if (item.answered >= item.count) {
                        text(R.string.family_digest_help_all_answered)
                    } else {
                        plural(
                            R.plurals.family_digest_help_unanswered,
                            item.count - item.answered,
                            item.count - item.answered,
                        )
                    },
                tone = if (item.answered >= item.count) LineTone.Calm else LineTone.Attention,
            )
        }

        DigestItem.Inactive -> {
            DigestLine(title = text(R.string.family_digest_inactive, parent), detail = null, tone = LineTone.Calm)
        }
    }

/** The day at a glance for the helper's "Today" card: counts only, each shown as a chip when above zero. */
data class DigestSummary(
    val done: Int = 0,
    val waiting: Int = 0,
    val failed: Int = 0,
    val scams: Int = 0,
    val helpOpen: Int = 0,
)

fun digestSummary(items: List<DigestItem>): DigestSummary =
    items.fold(DigestSummary()) { acc, item ->
        when (item) {
            is DigestItem.Task -> {
                when (item.state) {
                    FamilyTaskState.Succeeded -> acc.copy(done = acc.done + 1)
                    FamilyTaskState.Failed -> acc.copy(failed = acc.failed + 1)
                    FamilyTaskState.WaitingApproval, FamilyTaskState.WaitingUser -> acc.copy(waiting = acc.waiting + 1)
                    else -> acc
                }
            }

            is DigestItem.Scam -> {
                acc.copy(scams = acc.scams + item.count)
            }

            is DigestItem.Help -> {
                acc.copy(helpOpen = acc.helpOpen + (item.count - item.answered).coerceAtLeast(0))
            }

            DigestItem.Inactive -> {
                acc
            }
        }
    }

private fun scamPlural(type: ScamType): Int =
    when (type) {
        ScamType.Call -> R.plurals.family_scam_calls
        ScamType.Sms -> R.plurals.family_scam_sms
        ScamType.Link -> R.plurals.family_scam_links
        ScamType.PaymentRequest -> R.plurals.family_scam_payment_requests
        ScamType.Other -> R.plurals.family_scam_other
    }

fun ScamType.noun(): UiText =
    text(
        when (this) {
            ScamType.Call -> R.string.family_scam_type_call
            ScamType.Sms -> R.string.family_scam_type_sms
            ScamType.Link -> R.string.family_scam_type_link
            ScamType.PaymentRequest -> R.string.family_scam_type_payment_request
            ScamType.Other -> R.string.family_scam_type_other
        },
    )

/** One alert, in a sentence about [parent]. */
fun alertLine(
    alert: FamilyAlert,
    parent: String,
): UiText =
    when (alert.kind) {
        AlertKind.Scam -> {
            text(R.string.family_alert_scam, (alert.scamType ?: ScamType.Other).noun(), parent)
        }

        AlertKind.TaskFailed -> {
            text(R.string.family_alert_task_failed, parent, (alert.category ?: TaskCategory.Other).noun())
        }

        AlertKind.StuckApproval -> {
            text(R.string.family_alert_stuck_approval, parent, (alert.category ?: TaskCategory.Other).noun())
        }

        AlertKind.Help -> {
            text(R.string.family_alert_help, parent)
        }

        AlertKind.Sos -> {
            text(R.string.family_alert_sos, parent)
        }

        AlertKind.NewHelperPending -> {
            text(R.string.family_alert_new_helper_pending, parent)
        }

        AlertKind.Unknown -> {
            text(R.string.family_alert_unknown, parent)
        }
    }

fun alertTone(kind: AlertKind): LineTone =
    when (kind) {
        AlertKind.Sos, AlertKind.Scam, AlertKind.NewHelperPending -> LineTone.Warning
        AlertKind.TaskFailed, AlertKind.StuckApproval, AlertKind.Help -> LineTone.Attention
        AlertKind.Unknown -> LineTone.Calm
    }

/** The state chip on a parent's card, for the helper. */
fun linkChip(
    link: FamilyLink,
    parent: String,
    now: Instant,
): UiText =
    when (link.state) {
        LinkState.Active -> {
            text(R.string.family_chip_active)
        }

        LinkState.Pending -> {
            text(R.string.family_chip_pending, parent)
        }

        LinkState.CoolingOff -> {
            val until = link.coolingUntil
            val days =
                until?.let { u ->
                    val left = Duration.between(now, u)
                    if (left.isNegative) 0 else ((left.toHours() + HOURS_PER_DAY - 1) / HOURS_PER_DAY).toInt()
                }
            if (days != null && days > 0) {
                plural(R.plurals.family_chip_cooling_days, days, parent, days)
            } else {
                text(R.string.family_chip_cooling, parent)
            }
        }

        LinkState.Declined, LinkState.Expired, LinkState.Ended, LinkState.Unknown -> {
            text(R.string.family_chip_ended)
        }
    }

private const val HOURS_PER_DAY = 24L

/** One line of the owner's access log: "Looked at your daily summary". */
fun accessLine(entry: AccessEntry): UiText =
    text(
        when (entry.what) {
            AccessWhat.Digest -> R.string.family_access_digest
            AccessWhat.TaskDetails -> R.string.family_access_task_details
            AccessWhat.HelpTask -> R.string.family_access_help_task
            AccessWhat.Suggested -> R.string.family_access_suggested
            AccessWhat.Unknown -> R.string.family_access_unknown
        },
    )

/** When a suggested routine runs, in words. Times and day names are written in the phone's language. */
fun scheduleText(
    schedule: com.pambilabs.core.data.routines.RoutineSchedule,
    locale: java.util.Locale = java.util.Locale.getDefault(),
): UiText {
    val clock =
        java.time.format.DateTimeFormatter
            .ofLocalizedTime(
                java.time.format.FormatStyle.SHORT,
            ).withLocale(locale)
    return when (schedule) {
        com.pambilabs.core.data.routines.RoutineSchedule.Manual -> {
            text(R.string.schedule_manual)
        }

        is com.pambilabs.core.data.routines.RoutineSchedule.Once -> {
            text(
                R.string.schedule_once,
                schedule.date.format(
                    java.time.format.DateTimeFormatter
                        .ofLocalizedDate(
                            java.time.format.FormatStyle.MEDIUM,
                        ).withLocale(locale),
                ),
                clock.format(schedule.time),
            )
        }

        is com.pambilabs.core.data.routines.RoutineSchedule.Daily -> {
            text(R.string.schedule_daily, clock.format(schedule.time))
        }

        is com.pambilabs.core.data.routines.RoutineSchedule.Weekdays -> {
            text(R.string.schedule_weekdays, clock.format(schedule.time))
        }

        is com.pambilabs.core.data.routines.RoutineSchedule.Weekly -> {
            text(
                R.string.schedule_weekly,
                schedule.days.sorted().joinToString(", ") {
                    it.getDisplayName(java.time.format.TextStyle.FULL, locale)
                },
                clock.format(schedule.time),
            )
        }

        is com.pambilabs.core.data.routines.RoutineSchedule.Monthly -> {
            text(R.string.schedule_monthly, schedule.dayOfMonth, clock.format(schedule.time))
        }

        is com.pambilabs.core.data.routines.RoutineSchedule.Custom -> {
            text(R.string.schedule_custom)
        }
    }
}
