package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.StepDto
import com.pambilabs.core.database.ActivityStepEntity
import com.pambilabs.core.database.DEFAULT_CHAT_ID
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToInt

/** What kind of thing Pambi did. [Unknown] is a kind from a newer backend: shown generically, never a crash. */
enum class StepKind {
    Plan,
    Search,
    Open,
    Action,
    Option,
    Skip,
    Decision,
    Thinking,
    Check,
    Wait,
    Done,
    Failed,

    /** A government form being filled by voice: one card that fills in ([TaskStep.form]). */
    Form,

    /** The portal's acknowledgement number, checked on the portal's own page ([TaskStep.receipt]). */
    Receipt,
    Unknown,
}

/** The government form Pambi fills by voice. Unknown portals come as [Other]. */
enum class GovPortal { Cpgrams, Nch, Other }

/** One field of a [GovForm]: the app names it by [key] in the user's language; [value] is the user's own answer. */
data class GovFormField(
    val key: String,
    val required: Boolean,
    val filled: Boolean,
    val value: String?,
)

data class GovForm(
    val portal: GovPortal,
    val complete: Boolean,
    val fields: List<GovFormField>,
)

data class GovReceipt(
    val portal: GovPortal,
    /** The acknowledgement number exactly as the portal shows it, such as "DARPG/E/2026/0004567". */
    val reference: String,
    /** The portal's own status page; only an https page on the portal's site is kept. */
    val statusUrl: String?,
)

enum class StepStatus { Running, Done, Failed }

enum class StepAction { SearchSite, AddToCart, Fill, Select, Login, Read, Other }

/** Why a place was skipped, or ([Cancelled]) that a `failed` task was stopped by the user. */
enum class SkipReason { Unavailable, Blocked, LoginNeeded, Cancelled, Other }

/** Why Pambi picked one place over the others. */
enum class PickRule { Cheapest, Fastest, Balanced, Other }

enum class WaitingFor { Question, Otp, Approval, Takeover, Other }

/**
 * One step of a task. Everything the app shows about it is built from these structured fields with the app's own
 * words, in the user's language. Only [query] (what Pambi searched the web for) and [text] (Pambi's own short note
 * on a [StepKind.Thinking] step) are free text, shown as they are.
 */
data class TaskStep(
    /** The backend's task id. */
    val taskId: String,
    val chatId: String,
    val seq: Int,
    val kind: StepKind,
    val status: StepStatus,
    val atMillis: Long,
    /** The web address the step was on, such as "blinkit.com". */
    val site: String? = null,
    val query: String? = null,
    val text: String? = null,
    /** The merchant's own price text, such as "₹77". */
    val price: String? = null,
    val etaMinutes: Int? = null,
    val action: StepAction? = null,
    val reason: SkipReason? = null,
    val rule: PickRule? = null,
    val waiting: WaitingFor? = null,
    /** The places a [StepKind.Plan] will look at. */
    val sites: List<String> = emptyList(),
    /** Set on a [StepKind.Form] step. */
    val form: GovForm? = null,
    /** Set on a [StepKind.Receipt] step. */
    val receipt: GovReceipt? = null,
)

/** Null when the step cannot be placed: it has no task or no position in it. */
internal fun StepDto.toStep(now: () -> Long): TaskStep? {
    val task = taskId?.takeIf { it.isNotBlank() } ?: return null
    val position = seq?.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt() ?: return null
    return TaskStep(
        taskId = task,
        chatId = chatId?.takeIf { it.isNotBlank() } ?: DEFAULT_CHAT_ID,
        seq = position,
        kind = stepKind(kind),
        status = stepStatus(status),
        atMillis = parseInstant(at) ?: now(),
        site = site?.takeIf { it.isNotBlank() },
        query = query?.takeIf { it.isNotBlank() },
        text = text?.takeIf { it.isNotBlank() },
        price = (price as? JsonPrimitive)?.let { p -> if (p.isString) p.content else p.doubleOrNull?.let(::rupees) },
        etaMinutes = (etaMinutes as? JsonPrimitive)?.let { p -> p.content.toDoubleOrNull()?.roundToInt() },
        action = action?.let(::stepAction),
        reason = reason?.let(::skipReason),
        rule = rule?.let(::pickRule),
        waiting = waiting?.let(::waitingFor),
        sites = sites.orEmpty().filter { it.isNotBlank() },
        form = formOf(),
        receipt = receiptOf(),
    )
}

private fun govPortal(value: String?): GovPortal =
    when (value) {
        "cpgrams" -> GovPortal.Cpgrams
        "nch" -> GovPortal.Nch
        else -> GovPortal.Other
    }

private fun StepDto.formOf(): GovForm? {
    if (kind != "form") return null
    val list =
        fields.orEmpty().mapNotNull { f ->
            val key = f.key?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            GovFormField(key, f.required, f.filled, f.value?.takeIf { f.filled && it.isNotBlank() })
        }
    return GovForm(govPortal(portal), complete == true, list)
}

private fun StepDto.receiptOf(): GovReceipt? {
    if (kind != "receipt") return null
    val ref = reference?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_REFERENCE } ?: return null
    // Only the portal's own https page opens from the card.
    val url =
        statusUrl?.takeIf { u ->
            site != null && u.startsWith("https://") &&
                hostOf(u)?.let { it == site || it.endsWith(".$site") } == true
        }
    return GovReceipt(govPortal(portal), ref, url)
}

private fun hostOf(url: String): String? =
    runCatching {
        java.net
            .URI(url)
            .host
            ?.lowercase()
    }.getOrNull()

private const val MAX_REFERENCE = 40

/** A bare number for a price is taken as rupees: 77 is "₹77", 77.5 is "₹77.50". */
private fun rupees(value: Double): String =
    if (value % 1.0 == 0.0) "₹${value.toLong()}" else "₹" + String.format(java.util.Locale.ROOT, "%.2f", value)

private fun parseInstant(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
}

internal fun stepKind(value: String?): StepKind =
    when (value) {
        "plan" -> StepKind.Plan
        "search" -> StepKind.Search
        "open" -> StepKind.Open
        "action" -> StepKind.Action
        "option" -> StepKind.Option
        "skip" -> StepKind.Skip
        "decision" -> StepKind.Decision
        "thinking" -> StepKind.Thinking
        "check" -> StepKind.Check
        "wait" -> StepKind.Wait
        "done" -> StepKind.Done
        "failed" -> StepKind.Failed
        "form" -> StepKind.Form
        "receipt" -> StepKind.Receipt
        else -> StepKind.Unknown
    }

internal fun stepStatus(value: String?): StepStatus =
    when (value) {
        "done" -> StepStatus.Done
        "failed" -> StepStatus.Failed
        else -> StepStatus.Running
    }

private fun stepAction(value: String): StepAction =
    when (value) {
        "search_site" -> StepAction.SearchSite
        "add_to_cart" -> StepAction.AddToCart
        "fill" -> StepAction.Fill
        "select" -> StepAction.Select
        "login" -> StepAction.Login
        "read" -> StepAction.Read
        else -> StepAction.Other
    }

private fun skipReason(value: String): SkipReason =
    when (value) {
        "unavailable" -> SkipReason.Unavailable
        "blocked" -> SkipReason.Blocked
        "login_needed" -> SkipReason.LoginNeeded
        "cancelled" -> SkipReason.Cancelled
        else -> SkipReason.Other
    }

private fun pickRule(value: String): PickRule =
    when (value) {
        "cheapest" -> PickRule.Cheapest
        "fastest" -> PickRule.Fastest
        "balanced" -> PickRule.Balanced
        else -> PickRule.Other
    }

private fun waitingFor(value: String): WaitingFor =
    when (value) {
        "question" -> WaitingFor.Question
        "otp" -> WaitingFor.Otp
        "approval" -> WaitingFor.Approval
        "takeover" -> WaitingFor.Takeover
        else -> WaitingFor.Other
    }

// Stored with the app's own names, so the database never depends on the backend's spelling.

internal fun TaskStep.toEntity() =
    ActivityStepEntity(
        taskId = taskId,
        seq = seq,
        chatId = chatId,
        kind = kind.name,
        status = status.name,
        site = site,
        query = query,
        text = text,
        price = price,
        etaMinutes = etaMinutes,
        action = action?.name,
        reason = reason?.name,
        rule = rule?.name,
        waiting = waiting?.name,
        sites = sites.takeIf { it.isNotEmpty() }?.joinToString(","),
        atMillis = atMillis,
    )

internal fun ActivityStepEntity.toModel() =
    TaskStep(
        taskId = taskId,
        chatId = chatId,
        seq = seq,
        kind = enumOr(kind, StepKind.Unknown),
        status = enumOr(status, StepStatus.Running),
        atMillis = atMillis,
        site = site,
        query = query,
        text = text,
        price = price,
        etaMinutes = etaMinutes,
        action = action?.let { enumOr(it, StepAction.Other) },
        reason = reason?.let { enumOr(it, SkipReason.Other) },
        rule = rule?.let { enumOr(it, PickRule.Other) },
        waiting = waiting?.let { enumOr(it, WaitingFor.Other) },
        sites = sites?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
    )

private inline fun <reified E : Enum<E>> enumOr(
    name: String,
    fallback: E,
): E = enumValues<E>().firstOrNull { it.name == name } ?: fallback
