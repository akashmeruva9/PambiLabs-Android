package com.pambilabs.core.data.family

import com.pambilabs.core.data.connections.BackendConnectionsRepository
import com.pambilabs.core.data.network.AccessEntryDto
import com.pambilabs.core.data.network.AlertDto
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.AskHelpBody
import com.pambilabs.core.data.network.ConsentDto
import com.pambilabs.core.data.network.DigestDto
import com.pambilabs.core.data.network.DigestItemDto
import com.pambilabs.core.data.network.FamilyApi
import com.pambilabs.core.data.network.HelpDto
import com.pambilabs.core.data.network.HelperTaskDto
import com.pambilabs.core.data.network.InviteDto
import com.pambilabs.core.data.network.LinkChangesBody
import com.pambilabs.core.data.network.LinkDto
import com.pambilabs.core.data.network.ProposalBody
import com.pambilabs.core.data.network.ProposalDto
import com.pambilabs.core.data.network.RedeemBody
import com.pambilabs.core.data.network.RedeemDto
import com.pambilabs.core.data.network.RoutineDto
import com.pambilabs.core.data.network.SignedScopesBody
import com.pambilabs.core.data.routines.BackendRoutinesRepository
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.voice.Recording
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

@Suppress("TooManyFunctions")
internal class BackendFamilyRepository(
    private val api: FamilyApi,
    private val sessions: SessionStore,
    private val newKey: () -> String,
) : FamilyRepository {
    override suspend fun createInvite(): FamilyResult<FamilyInvite> =
        api.createInvite(newKey(), FamilyLimits.HELPER_TERMS_VERSION).toResult { it.toInvite() }

    override suspend fun rotateInvite(id: String): FamilyResult<FamilyInvite> =
        api.rotateInvite(newKey(), id).toResult { it.toInvite() }

    override suspend fun deleteInvite(id: String): FamilyResult<Unit> = api.deleteInvite(id).toResult { }

    override suspend fun redeemQr(qr: FamilyQr): FamilyResult<RedeemedInvite> =
        api.redeemInvite(newKey(), RedeemBody(qr = qr.raw)).toResult { it.toRedeemed() }

    override suspend fun redeemCode(code: String): FamilyResult<RedeemedInvite> {
        val digits = FamilyQr.normalizeCode(code) ?: return FamilyResult.Failure(FamilyError.InvalidInvite)
        return api.redeemInvite(newKey(), RedeemBody(code = digits)).toResult { it.toRedeemed() }
    }

    override suspend fun accept(
        linkId: String,
        scopes: Set<String>,
        label: String?,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink> {
        val deviceId = deviceId() ?: return FamilyResult.Failure(FamilyError.SignatureRequired)
        val body =
            SignedScopesBody(
                scopes = FamilySigning.signedScopes(scopes),
                label = label?.trim()?.ifEmpty { null },
                consentVersion = consentVersion,
                deviceId = deviceId,
                signature = signatureBase64,
            )
        return api.acceptLink(newKey(), linkId, body).toResult { it.toLink() }
    }

    override suspend fun confirm(
        linkId: String,
        scopes: Set<String>,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink> {
        val deviceId = deviceId() ?: return FamilyResult.Failure(FamilyError.SignatureRequired)
        val body =
            SignedScopesBody(
                scopes = FamilySigning.signedScopes(scopes),
                consentVersion = consentVersion,
                deviceId = deviceId,
                signature = signatureBase64,
            )
        return api.confirmLink(newKey(), linkId, body).toResult { it.toLink() }
    }

    override suspend fun decline(linkId: String): FamilyResult<FamilyLink> =
        api.declineLink(newKey(), linkId).toResult { it.toLink() }

    override suspend fun keep(linkId: String): FamilyResult<FamilyLink> =
        api.keepLink(newKey(), linkId).toResult { it.toLink() }

    override suspend fun reconsent(
        linkId: String,
        keep: Boolean,
    ): FamilyResult<FamilyLink> = api.reconsent(newKey(), linkId, keep).toResult { it.toLink() }

    override suspend fun links(): FamilyResult<List<FamilyLink>> =
        api.links().toResult { list -> list.map { it.toLink() } }

    override suspend fun link(id: String): FamilyResult<FamilyLink> = api.link(id).toResult { it.toLink() }

    override suspend fun narrowScopes(
        linkId: String,
        scopes: Set<String>,
    ): FamilyResult<FamilyLink> =
        api.updateLink(linkId, LinkChangesBody(scopes = FamilySigning.signedScopes(scopes))).toResult { it.toLink() }

    override suspend fun widenScopes(
        linkId: String,
        scopes: Set<String>,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink> {
        val deviceId = deviceId() ?: return FamilyResult.Failure(FamilyError.SignatureRequired)
        val body =
            LinkChangesBody(
                scopes = FamilySigning.signedScopes(scopes),
                consentVersion = consentVersion,
                deviceId = deviceId,
                signature = signatureBase64,
            )
        return api.updateLink(linkId, body).toResult { it.toLink() }
    }

    override suspend fun setLabel(
        linkId: String,
        label: String,
    ): FamilyResult<FamilyLink> {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return FamilyResult.Failure(FamilyError.Invalid)
        return api.updateLink(linkId, LinkChangesBody(label = trimmed)).toResult { it.toLink() }
    }

    override suspend fun setDigestTime(
        linkId: String,
        time: LocalTime,
    ): FamilyResult<FamilyLink> =
        api.updateLink(linkId, LinkChangesBody(digestTime = CLOCK.format(time))).toResult { it.toLink() }

    override suspend fun end(
        linkId: String,
        tellHelper: Boolean,
    ): FamilyResult<Unit> = api.endLink(linkId, tellHelper).toResult { }

    override suspend fun requestScope(
        linkId: String,
        scope: String,
    ): FamilyResult<Unit> = api.requestScope(newKey(), linkId, scope).toResult { }

    override suspend fun accessLog(): FamilyResult<List<AccessEntry>> =
        api.accessLog(ACCESS_LOG_LIMIT).toResult { list -> list.mapNotNull { it.toEntry() } }

    override suspend fun suggest(
        linkId: String,
        title: String,
        prompt: String,
        schedule: RoutineSchedule?,
    ): FamilyResult<FamilyProposal> {
        val t = title.trim()
        val p = prompt.trim()
        if (t.isEmpty() || t.length > FamilyLimits.MAX_TITLE ||
            p.length !in FamilyLimits.MIN_PROMPT..FamilyLimits.MAX_PROMPT
        ) {
            return FamilyResult.Failure(FamilyError.Invalid)
        }
        val body =
            if (schedule == null) {
                ProposalBody(kind = "task", title = t, prompt = p)
            } else {
                val dto =
                    BackendRoutinesRepository.scheduleDto(schedule)
                        ?: return FamilyResult.Failure(FamilyError.Invalid)
                ProposalBody(kind = "routine", title = t, prompt = p, schedule = dto)
            }
        return api.createProposal(newKey(), linkId, body).toResult { it.toProposal(linkId) }
    }

    override suspend fun proposalsOn(linkId: String): FamilyResult<List<FamilyProposal>> =
        api.linkProposals(linkId).toResult { list -> list.map { it.toProposal(linkId) } }

    override suspend fun withdraw(proposalId: String): FamilyResult<Unit> =
        api.withdrawProposal(proposalId).toResult { }

    override suspend fun pendingProposals(): FamilyResult<List<FamilyProposal>> =
        api.ownerProposals().toResult { list ->
            list.map { it.toProposal("") }.filter { it.state == ProposalState.Pending && it.prompt.isNotBlank() }
        }

    override suspend fun acceptProposal(id: String): FamilyResult<AcceptedProposal> =
        api.acceptProposal(newKey(), id).toResult {
            val chat = it.chatId
            if (it.routine == null && !chat.isNullOrBlank()) {
                AcceptedProposal.TaskStarted(chat)
            } else {
                AcceptedProposal.RoutineMade(it.routine?.toRoutine())
            }
        }

    override suspend fun declineProposal(id: String): FamilyResult<Unit> =
        api.declineProposal(newKey(), id).toResult { }

    override suspend fun suggestedRoutines(linkId: String): FamilyResult<List<Routine>> =
        api.helperRoutines(linkId).toResult { list -> list.map { it.toRoutine() } }

    override suspend fun setSuggestedRoutineEnabled(
        linkId: String,
        routineId: String,
        enabled: Boolean,
    ): FamilyResult<Routine> = api.setHelperRoutineEnabled(linkId, routineId, enabled).toResult { it.toRoutine() }

    override suspend fun digestToday(linkId: String): FamilyResult<FamilyDigest> =
        api.digestToday(linkId).toResult { it.toDigest(linkId) }

    override suspend fun alerts(linkId: String?): FamilyResult<List<FamilyAlert>> =
        api.alerts(linkId, ALERTS_LIMIT).toResult { list -> list.mapNotNull { it.toAlert() } }

    override suspend fun markSeen(alertId: String): FamilyResult<Unit> =
        api.markAlertSeen(newKey(), alertId).toResult { }

    override suspend fun helperTask(
        linkId: String,
        taskId: String,
    ): FamilyResult<HelperTask> = api.helperTask(linkId, taskId).toResult { it.toHelperTask() }

    override suspend fun askForHelp(
        text: String?,
        taskId: String?,
        linkId: String?,
    ): FamilyResult<Int> {
        val words = text?.trim()?.take(FamilyLimits.MAX_HELP_TEXT)?.ifEmpty { null }
        return api.askHelp(newKey(), AskHelpBody(words, taskId, linkId)).toResult { it.sentTo ?: 0 }
    }

    override suspend fun myHelpRequests(): FamilyResult<List<HelpRequest>> =
        api.myHelp().toResult { list -> list.map { it.toHelp() } }

    override suspend fun closeHelp(id: String): FamilyResult<Unit> = api.closeHelp(newKey(), id).toResult { }

    override suspend fun helpForMe(includeClosed: Boolean): FamilyResult<List<HelpRequest>> =
        api.helperHelp(includeClosed).toResult { list -> list.map { it.toHelp() } }

    override suspend fun reply(
        helpId: String,
        text: String,
    ): FamilyResult<Unit> {
        val words = text.trim()
        if (words.isEmpty() || words.length > FamilyLimits.MAX_REPLY_TEXT) {
            return FamilyResult.Failure(FamilyError.Invalid)
        }
        return api.replyHelp(newKey(), helpId, words).toResult { }
    }

    override suspend fun replyByVoice(
        helpId: String,
        recording: Recording,
    ): FamilyResult<String> =
        api.replyHelpVoice(newKey(), helpId, recording.bytes, recording.mimeType).toResult { it.text.orEmpty() }

    override suspend fun sos(): FamilyResult<Int> = api.sos(newKey()).toResult { it.alerted ?: 0 }

    private suspend fun deviceId(): String? = sessions.read()?.deviceId?.takeIf { it.isNotBlank() }

    private fun <T, R> ApiResult<T>.toResult(transform: (T) -> R): FamilyResult<R> =
        when (this) {
            is ApiResult.Ok -> FamilyResult.Success(transform(value))
            is ApiResult.Failure -> FamilyResult.Failure(errorOf(status, code, retryAfterSeconds))
            ApiResult.Offline -> FamilyResult.Failure(FamilyError.Network)
            ApiResult.SignedOut -> FamilyResult.Failure(FamilyError.SignedOut)
        }

    internal companion object {
        private const val ACCESS_LOG_LIMIT = 50
        private const val ALERTS_LIMIT = 50
        private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /** The stable problem code first; the status only when there is no code the app knows. */
        @Suppress("MagicNumber", "CyclomaticComplexMethod")
        fun errorOf(
            status: Int,
            code: String?,
            retryAfterSeconds: Long? = null,
        ): FamilyError =
            when (code) {
                "only_owner" -> {
                    FamilyError.OnlyOwner
                }

                "only_helper" -> {
                    FamilyError.OnlyHelper
                }

                "bad_signature" -> {
                    FamilyError.BadSignature
                }

                "signature_required" -> {
                    FamilyError.SignatureRequired
                }

                "invalid_invite" -> {
                    FamilyError.InvalidInvite
                }

                "too_many_attempts" -> {
                    FamilyError.TooManyAttempts(retryAfterSeconds)
                }

                "self" -> {
                    FamilyError.Self
                }

                "already_linked" -> {
                    FamilyError.AlreadyLinked
                }

                "too_many_links" -> {
                    FamilyError.TooManyLinks
                }

                "too_many_invites" -> {
                    FamilyError.TooManyInvites
                }

                "no_helpers" -> {
                    FamilyError.NoHelpers
                }

                "not_allowed_for_suggestions" -> {
                    FamilyError.NotAllowedForSuggestions
                }

                "too_many_pending" -> {
                    FamilyError.TooManyPending
                }

                "wrong_state" -> {
                    FamilyError.WrongState
                }

                "too_early" -> {
                    FamilyError.TooEarly
                }

                "asked_recently" -> {
                    FamilyError.AskedRecently
                }

                else -> {
                    when (status) {
                        400, 422 -> FamilyError.Invalid
                        403 -> FamilyError.OnlyOwner
                        404 -> FamilyError.NotFound
                        409 -> FamilyError.WrongState
                        429 -> FamilyError.TooManyAttempts(retryAfterSeconds)
                        503 -> FamilyError.SpeechOff
                        else -> FamilyError.Unknown
                    }
                }
            }

        fun linkStateOf(value: String?): LinkState =
            when (value) {
                "pending" -> LinkState.Pending
                "cooling_off" -> LinkState.CoolingOff
                "active" -> LinkState.Active
                "declined" -> LinkState.Declined
                "expired" -> LinkState.Expired
                "ended", "revoked" -> LinkState.Ended
                else -> LinkState.Unknown
            }

        fun categoryOf(value: String?): TaskCategory =
            when (value) {
                "bill" -> TaskCategory.Bill
                "recharge" -> TaskCategory.Recharge
                "groceries" -> TaskCategory.Groceries
                "pharmacy" -> TaskCategory.Pharmacy
                "restaurant_food" -> TaskCategory.RestaurantFood
                "shopping" -> TaskCategory.Shopping
                "travel" -> TaskCategory.Travel
                "tickets" -> TaskCategory.Tickets
                "appointment" -> TaskCategory.Appointment
                else -> TaskCategory.Other
            }

        fun taskStateOf(value: String?): FamilyTaskState =
            when (value) {
                "running" -> FamilyTaskState.Running
                "waiting_approval" -> FamilyTaskState.WaitingApproval
                "waiting_user" -> FamilyTaskState.WaitingUser
                "succeeded" -> FamilyTaskState.Succeeded
                "failed" -> FamilyTaskState.Failed
                "cancelled" -> FamilyTaskState.Cancelled
                else -> FamilyTaskState.Unknown
            }

        fun scamTypeOf(value: String?): ScamType =
            when (value) {
                "call" -> ScamType.Call
                "sms" -> ScamType.Sms
                "link" -> ScamType.Link
                "payment_request" -> ScamType.PaymentRequest
                else -> ScamType.Other
            }

        fun alertKindOf(value: String?): AlertKind =
            when (value) {
                "scam" -> AlertKind.Scam
                "task_failed" -> AlertKind.TaskFailed
                "stuck_approval" -> AlertKind.StuckApproval
                "help" -> AlertKind.Help
                "sos" -> AlertKind.Sos
                "new_helper_pending" -> AlertKind.NewHelperPending
                else -> AlertKind.Unknown
            }

        /** One digest item, or null for a kind this app does not know yet (skipped, never shown raw). */
        fun digestItemOf(dto: DigestItemDto): DigestItem? =
            when (dto.kind) {
                "task" -> {
                    DigestItem.Task(
                        category = categoryOf(dto.category),
                        state = taskStateOf(dto.state),
                        at = parseTime(dto.at),
                        since = parseTime(dto.since),
                        routine = dto.routine == true,
                        suggestedByYou = dto.suggestedByYou == true,
                        taskId = dto.taskId?.ifBlank { null },
                        site = dto.site?.trim()?.takeIf { SITE.matches(it) },
                        total = (dto.total as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { TOTAL.matches(it) },
                        goal =
                            dto.goal
                                ?.trim()
                                ?.take(MAX_GOAL)
                                ?.ifEmpty { null },
                    )
                }

                "scam" -> {
                    DigestItem.Scam(scamTypeOf(dto.scamType), (dto.count ?: 1).coerceAtLeast(1))
                }

                "help" -> {
                    val count = (dto.count ?: 1).coerceAtLeast(1)
                    DigestItem.Help(count, (dto.answered ?: 0).coerceIn(0, count))
                }

                "inactive" -> {
                    DigestItem.Inactive
                }

                else -> {
                    null
                }
            }

        private const val MAX_GOAL = 80

        /** A registrable domain such as paytm.com; anything else is dropped rather than shown. */
        private val SITE = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+$", RegexOption.IGNORE_CASE)

        /** A checked amount such as ₹299 or ₹1,299.50. */
        private val TOTAL = Regex("^₹\\s?[0-9][0-9,]*(\\.[0-9]{1,2})?$")

        private fun parseTime(text: String?) = BackendConnectionsRepository.parseTime(text)

        private fun parseDate(text: String?): LocalDate? =
            try {
                text?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it.take(DATE_LENGTH)) }
            } catch (_: DateTimeParseException) {
                null
            }

        private const val DATE_LENGTH = 10

        private fun parseClock(text: String?): LocalTime? =
            try {
                text?.let { LocalTime.parse(it) }
            } catch (_: DateTimeParseException) {
                null
            }

        fun LinkDto.toLink(): FamilyLink {
            val name = other?.name?.trim().orEmpty()
            return FamilyLink(
                id = id,
                role =
                    when (role) {
                        "owner" -> LinkRole.Owner
                        "helper" -> LinkRole.Helper
                        else -> LinkRole.Unknown
                    },
                state = linkStateOf(state),
                method = method.orEmpty(),
                other =
                    OtherPerson(
                        name = name,
                        phoneLast4 = other?.phoneLast4?.takeIf { LAST4.matches(it) },
                        memberSince = parseDate(other?.memberSince),
                    ),
                label = label?.trim()?.ifEmpty { null } ?: name,
                scopes = scopes.map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                digestTime = parseClock(digestTime),
                acceptedAt = parseTime(acceptedAt),
                coolingUntil = parseTime(coolingUntil),
                undoUntil = parseTime(undoUntil),
                reconsentDue = parseTime(reconsentDue),
                endedAt = parseTime(endedAt),
                scopeRequests =
                    scopeRequests
                        .mapNotNull { element ->
                            when (element) {
                                is JsonPrimitive -> element.contentOrNull
                                is JsonObject -> (element["scope"] as? JsonPrimitive)?.contentOrNull
                                else -> null
                            }
                        }.toSet(),
            )
        }

        private val LAST4 = Regex("^[0-9]{4}$")

        private fun InviteDto.toInvite() =
            FamilyInvite(
                id = id,
                code = code.orEmpty(),
                qr = qr.orEmpty(),
                expiresAt = parseTime(expiresAt),
                qrExpiresAt = parseTime(qrExpiresAt),
            )

        private fun RedeemDto.toRedeemed() = RedeemedInvite(link.toLink(), consent.toConsent())

        private fun ConsentDto?.toConsent(): FamilyConsent {
            val available =
                this?.scopesAvailable?.takeIf { it.isNotEmpty() }
                    ?: FamilyScopes.ORDER
            val defaults = this?.scopesDefault?.toSet() ?: FamilyScopes.DEFAULTS
            return FamilyConsent(
                version = this?.version?.ifBlank { null } ?: DEFAULT_CONSENT_VERSION,
                defaults = defaults - FamilyScopes.SOS,
                // Listed in the app's order; ones the app does not know go last, so they can still be read.
                available =
                    available
                        .filter { it != FamilyScopes.SOS }
                        .distinct()
                        .sortedBy { FamilyScopes.ORDER.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                always = this?.always?.toSet()?.ifEmpty { null } ?: setOf(FamilyScopes.SOS),
            )
        }

        /** What the backend's consent text is called today; only used when the redeem answer omits it. */
        private const val DEFAULT_CONSENT_VERSION = "fo-1"

        private fun ProposalDto.toProposal(fallbackLink: String) =
            FamilyProposal(
                id = id,
                linkId = linkId ?: fallbackLink,
                from = from?.trim().orEmpty(),
                kind =
                    when (kind) {
                        "routine" -> ProposalKind.Routine
                        "task" -> ProposalKind.Task
                        else -> ProposalKind.Unknown
                    },
                title = title?.trim().orEmpty(),
                prompt = prompt?.trim().orEmpty(),
                schedule = schedule?.let { BackendRoutinesRepository.scheduleOf(it) },
                state =
                    when (state ?: "pending") {
                        "pending" -> ProposalState.Pending
                        "accepted" -> ProposalState.Accepted
                        "declined" -> ProposalState.Declined
                        "expired" -> ProposalState.Expired
                        "withdrawn" -> ProposalState.Withdrawn
                        else -> ProposalState.Unknown
                    },
                createdAt = parseTime(createdAt),
                expiresAt = parseTime(expiresAt),
            )

        private fun RoutineDto.toRoutine(): Routine =
            Routine(
                id = id,
                title = title.orEmpty(),
                prompt = prompt.orEmpty(),
                schedule = BackendRoutinesRepository.scheduleOf(schedule),
                enabled = enabled ?: true,
                chatId = chatId.orEmpty(),
                nextRunAt = parseTime(nextRunAt),
                lastRunAt = parseTime(lastRunAt),
                lastStatus = BackendRoutinesRepository.statusOf(lastStatus),
            )

        fun DigestDto.toDigest(fallbackLink: String) =
            FamilyDigest(
                id = id,
                linkId = linkId ?: fallbackLink,
                day = parseDate(day),
                items = items.mapNotNull { digestItemOf(it) },
            )

        private fun AlertDto.toAlert(): FamilyAlert? {
            val kind = alertKindOf(kind)
            // An alert kind this app cannot word is not shown: it still counts in the digest.
            if (kind == AlertKind.Unknown) return null
            return FamilyAlert(
                id = id,
                linkId = linkId.orEmpty(),
                kind = kind,
                scamType = detail?.scamType?.let { scamTypeOf(it) },
                category = detail?.category?.let { categoryOf(it) },
                helpId = detail?.helpId ?: refId?.takeIf { kind == AlertKind.Help },
                createdAt = parseTime(createdAt),
                seen = seenAt != null,
            )
        }

        private fun HelperTaskDto.toHelperTask() =
            HelperTask(
                id = id,
                state = taskStateOf(state),
                category = categoryOf(category),
                site = site?.trim()?.takeIf { SITE.matches(it) },
                goal = goal?.trim()?.take(MAX_GOAL)?.ifEmpty { null },
                approvalState = approval?.state,
                approvalHost = approval?.host,
                approvalExpiresAt = parseTime(approval?.expiresAt),
                quote =
                    approval?.quote?.let {
                        HelperQuote(it.title, it.seller, it.total, it.details, it.payment, it.cancellation)
                    },
            )

        private fun HelpDto.toHelp() =
            HelpRequest(
                id = id,
                linkId = linkId.orEmpty(),
                from = from?.trim().orEmpty(),
                text = text?.trim().orEmpty(),
                taskId = taskId?.ifBlank { null },
                state =
                    when (state) {
                        "open", null -> HelpState.Open
                        "closed" -> HelpState.Closed
                        else -> HelpState.Unknown
                    },
                createdAt = parseTime(createdAt),
                replies =
                    replies.mapNotNull { r ->
                        val words = r.text?.trim().orEmpty()
                        if (words.isEmpty()) {
                            null
                        } else {
                            HelpReply(r.id.orEmpty(), words, parseTime(r.createdAt), r.mine == true, r.from)
                        }
                    },
            )

        private fun AccessEntryDto.toEntry(): AccessEntry? {
            val link = linkId ?: return null
            return AccessEntry(
                linkId = link,
                helper = helper?.trim().orEmpty(),
                what =
                    when (what) {
                        "digest" -> AccessWhat.Digest
                        "task_details" -> AccessWhat.TaskDetails
                        "help_task" -> AccessWhat.HelpTask
                        "suggested" -> AccessWhat.Suggested
                        else -> AccessWhat.Unknown
                    },
                at = parseTime(at),
            )
        }
    }
}
