package com.pambilabs.core.data.family

import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

// Family mode (docs/family.md in PambiLabs-Backend). The owner is the person whose account a link is about (usually a
// parent); a helper links in to help (usually an adult child). The owner stays in charge: a helper never approves,
// pays or changes what they can see.

/** The caller's role on a link. */
enum class LinkRole { Owner, Helper, Unknown }

/** Where a link is. A value the app does not know yet is [Unknown] and is shown as "not linked". */
enum class LinkState {
    /** The owner scanned or typed the invite and has not said yes yet. */
    Pending,

    /** Code path: the owner said yes; the helper sees nothing until the owner confirms after the wait. */
    CoolingOff,
    Active,
    Declined,
    Expired,
    Ended,
    Unknown,
    ;

    val isLive: Boolean get() = this == Pending || this == CoolingOff || this == Active
}

/** The scopes the app knows how to explain. Scopes travel as their wire names, so new ones are kept, not lost. */
object FamilyScopes {
    const val DIGEST = "digest"
    const val ALERTS_SCAM = "alerts.scam"
    const val ALERTS_TASK_FAILED = "alerts.task_failed"
    const val ALERTS_HELP = "alerts.help"
    const val SUGGEST = "suggest"
    const val TASK_DETAILS = "task_details"
    const val SHARE_ADDRESSES = "share_addresses"
    const val INACTIVITY = "inactivity"

    /** Always on while a link is active; never chosen, never signed. */
    const val SOS = "sos"

    /** In the order the consent screen lists them. */
    val ORDER: List<String> =
        listOf(DIGEST, ALERTS_SCAM, ALERTS_TASK_FAILED, ALERTS_HELP, SUGGEST, TASK_DETAILS, INACTIVITY, SHARE_ADDRESSES)

    /** The documented defaults, used when the server sends no consent object. */
    val DEFAULTS: Set<String> = setOf(ALERTS_HELP, ALERTS_SCAM, ALERTS_TASK_FAILED, DIGEST, SUGGEST)

    /** Not built yet on the backend ("Do it for Papa"): shown off and locked. */
    val NOT_YET: Set<String> = setOf(SHARE_ADDRESSES)
}

/** The other person on a link, as the backend describes them. The helper's phone number is never sent. */
data class OtherPerson(
    /** Their Pambi name; may be empty. */
    val name: String,
    /** Owner only: the last 4 digits of the helper's verified phone. */
    val phoneLast4: String?,
    val memberSince: LocalDate?,
)

data class FamilyLink(
    val id: String,
    val role: LinkRole,
    val state: LinkState,
    /** "qr" or "code"; anything else is kept as sent. */
    val method: String,
    val other: OtherPerson,
    /** What the caller calls the other person; falls back to their name. Never blank when they have a name. */
    val label: String,
    val scopes: Set<String>,
    /** The helper's digest time (HH:MM, Asia/Kolkata); null for the owner. */
    val digestTime: LocalTime?,
    val acceptedAt: Instant?,
    val coolingUntil: Instant?,
    /** Set only while the 24-hour undo window is open and the owner has not tapped Keep. */
    val undoUntil: Instant?,
    val reconsentDue: Instant?,
    val endedAt: Instant?,
    /** Owner only: scopes the helper asked for that the owner has not answered. */
    val scopeRequests: Set<String>,
) {
    val isCodePath: Boolean get() = method == "code"

    fun undoOpen(now: Instant): Boolean = state == LinkState.Active && undoUntil?.isAfter(now) == true

    fun reconsentIsDue(now: Instant): Boolean = role == LinkRole.Owner && reconsentDue?.isAfter(now) == false

    /** Code path: the wait is over and the owner must confirm again. */
    fun confirmDue(now: Instant): Boolean =
        state == LinkState.CoolingOff && coolingUntil != null && !coolingUntil.isAfter(now)
}

/** What the owner is asked to agree to, from the redeem answer. */
data class FamilyConsent(
    val version: String,
    val defaults: Set<String>,
    val available: List<String>,
    val always: Set<String>,
)

/** A pending link and its consent, after the owner scanned or typed an invite. */
data class RedeemedInvite(
    val link: FamilyLink,
    val consent: FamilyConsent,
)

/** The helper's invite: a QR value that changes every 2 minutes, and an 8-digit code that does not. */
data class FamilyInvite(
    val id: String,
    val code: String,
    val qr: String,
    val expiresAt: Instant?,
    val qrExpiresAt: Instant?,
)

enum class ProposalKind { Routine, Task, Unknown }

enum class ProposalState { Pending, Accepted, Declined, Expired, Withdrawn, Unknown }

/** A job a helper suggested. It runs only after the owner hears it and says yes, and each run stops at review. */
data class FamilyProposal(
    val id: String,
    val linkId: String,
    /** The helper's name (owner's list only). */
    val from: String,
    val kind: ProposalKind,
    val title: String,
    val prompt: String,
    val schedule: RoutineSchedule?,
    val state: ProposalState,
    val createdAt: Instant?,
    val expiresAt: Instant?,
)

/** What the owner's yes to a suggestion made: their own routine, or a chat where the task starts. */
sealed interface AcceptedProposal {
    data class RoutineMade(
        val routine: Routine?,
    ) : AcceptedProposal

    data class TaskStarted(
        val chatId: String,
    ) : AcceptedProposal
}

enum class TaskCategory {
    Bill,
    Recharge,
    Groceries,
    Pharmacy,
    RestaurantFood,
    Shopping,
    Travel,
    Tickets,
    Appointment,
    Other,
}

enum class FamilyTaskState { Running, WaitingApproval, WaitingUser, Succeeded, Failed, Cancelled, Unknown }

enum class ScamType { Call, Sms, Link, PaymentRequest, Other }

/** One line of a digest, from structured state only. Kinds the app does not know are skipped when read. */
sealed interface DigestItem {
    data class Task(
        val category: TaskCategory,
        val state: FamilyTaskState,
        val at: Instant?,
        /** When it started waiting for the owner. */
        val since: Instant?,
        val routine: Boolean,
        val suggestedByYou: Boolean,
        /** With the task_details scope only. */
        val taskId: String?,
        val site: String?,
        val total: String?,
        /** The owner's own words, at most 80 characters, task_details only. */
        val goal: String?,
    ) : DigestItem

    data class Scam(
        val type: ScamType,
        val count: Int,
    ) : DigestItem

    data class Help(
        val count: Int,
        val answered: Int,
    ) : DigestItem

    /** "No Pambi use today", with the inactivity scope only. */
    data object Inactive : DigestItem
}

data class FamilyDigest(
    /** Null for today's live digest. */
    val id: String?,
    val linkId: String,
    val day: LocalDate?,
    val items: List<DigestItem>,
)

enum class AlertKind { Scam, TaskFailed, StuckApproval, Help, Sos, NewHelperPending, Unknown }

data class FamilyAlert(
    val id: String,
    val linkId: String,
    val kind: AlertKind,
    val scamType: ScamType?,
    val category: TaskCategory?,
    val helpId: String?,
    val createdAt: Instant?,
    val seen: Boolean,
)

data class HelpReply(
    val id: String,
    val text: String,
    val createdAt: Instant?,
    /** True on the helper's list for their own replies. */
    val mine: Boolean,
    /** The helper's name, on the owner's list. */
    val from: String?,
)

enum class HelpState { Open, Closed, Unknown }

/** A request for help: the owner's own words and the replies, shown as words people wrote, never instructions. */
data class HelpRequest(
    val id: String,
    val linkId: String,
    /** The owner's name or label (helper's list). */
    val from: String,
    val text: String,
    val taskId: String?,
    val state: HelpState,
    val createdAt: Instant?,
    val replies: List<HelpReply>,
)

/** A read-only copy of the quote a help request is about. There is nothing in it a helper could sign. */
data class HelperQuote(
    val title: String,
    val seller: String,
    val total: String,
    val details: String,
    val payment: String,
    val cancellation: String,
)

data class HelperTask(
    val id: String,
    val state: FamilyTaskState,
    val category: TaskCategory,
    val site: String?,
    val goal: String?,
    val approvalState: String?,
    val approvalHost: String?,
    val approvalExpiresAt: Instant?,
    val quote: HelperQuote?,
)

enum class AccessWhat { Digest, TaskDetails, HelpTask, Suggested, Unknown }

data class AccessEntry(
    val linkId: String,
    val helper: String,
    val what: AccessWhat,
    val at: Instant?,
)

enum class UiMode { Standard, Simple }

/** The account's own display choice, from `GET /v1/me`. */
data class UiPrefs(
    val mode: UiMode = UiMode.Standard,
    /** 1.0 to 2.0. */
    val textScale: Float = 1f,
) {
    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 2f
    }
}

/** Why a family call failed. Each maps to plain words with a next step on screen. */
sealed interface FamilyError {
    data object Network : FamilyError

    data object SignedOut : FamilyError

    /** Gone, or not the caller's. */
    data object NotFound : FamilyError

    data object OnlyOwner : FamilyError

    data object OnlyHelper : FamilyError

    data object BadSignature : FamilyError

    data object SignatureRequired : FamilyError

    /** Unknown, used or expired QR or code: one answer for all, on purpose. */
    data object InvalidInvite : FamilyError

    data class TooManyAttempts(
        val retryAfterSeconds: Long?,
    ) : FamilyError

    /** The owner scanned their own invite. */
    data object Self : FamilyError

    data object AlreadyLinked : FamilyError

    data object TooManyLinks : FamilyError

    data object TooManyInvites : FamilyError

    data object NoHelpers : FamilyError

    data object NotAllowedForSuggestions : FamilyError

    data object TooManyPending : FamilyError

    data object WrongState : FamilyError

    data object TooEarly : FamilyError

    data object AskedRecently : FamilyError

    data object AlreadyOn : FamilyError

    /** Speech is off on the server, so a voice reply cannot be sent; send words instead. */
    data object SpeechOff : FamilyError

    data object Invalid : FamilyError

    data object Unknown : FamilyError
}

sealed interface FamilyResult<out T> {
    data class Success<T>(
        val value: T,
    ) : FamilyResult<T>

    data class Failure(
        val error: FamilyError,
    ) : FamilyResult<Nothing>
}

/** The backend's limits, checked on the phone first. */
object FamilyLimits {
    const val MAX_HELP_TEXT = 500
    const val MAX_REPLY_TEXT = 1000
    const val MAX_TITLE = 60
    const val MIN_PROMPT = 3
    const val MAX_PROMPT = 500
    const val CODE_DIGITS = 8

    /** The QR on the helper's screen changes this often. */
    const val QR_ROTATE_MILLIS = 120_000L

    /** Versions of the texts each side agrees to. Change them with the wording (and the backend). */
    const val HELPER_TERMS_VERSION = "fh-1"

    /** The owner's consent text, signed with every widening after the link is made (the redeem answer names it then). */
    const val OWNER_CONSENT_VERSION = "fo-1"
}
