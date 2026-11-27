package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * INTERIM hand-written client for docs/family.md (family mode) in PambiLabs-Backend, and the simple-mode settings
 * on `/v1/me`. Every POST carries an Idempotency-Key. Nothing here can approve a payment: there is no such call.
 */
@Suppress("TooManyFunctions")
internal interface FamilyApi {
    // --- helper: invites ---
    suspend fun createInvite(
        idempotencyKey: String,
        termsVersion: String,
    ): ApiResult<InviteDto>

    suspend fun rotateInvite(
        idempotencyKey: String,
        id: String,
    ): ApiResult<InviteDto>

    suspend fun deleteInvite(id: String): ApiResult<Unit>

    // --- owner: redeem, accept, confirm, decline, keep, reconsent ---
    suspend fun redeemInvite(
        idempotencyKey: String,
        body: RedeemBody,
    ): ApiResult<RedeemDto>

    suspend fun acceptLink(
        idempotencyKey: String,
        id: String,
        body: SignedScopesBody,
    ): ApiResult<LinkDto>

    suspend fun confirmLink(
        idempotencyKey: String,
        id: String,
        body: SignedScopesBody,
    ): ApiResult<LinkDto>

    suspend fun declineLink(
        idempotencyKey: String,
        id: String,
    ): ApiResult<LinkDto>

    suspend fun keepLink(
        idempotencyKey: String,
        id: String,
    ): ApiResult<LinkDto>

    suspend fun reconsent(
        idempotencyKey: String,
        id: String,
        keep: Boolean,
    ): ApiResult<LinkDto>

    // --- both sides ---
    suspend fun links(): ApiResult<List<LinkDto>>

    suspend fun link(id: String): ApiResult<LinkDto>

    suspend fun updateLink(
        id: String,
        body: LinkChangesBody,
    ): ApiResult<LinkDto>

    /** [tellHelper] is sent only by the owner, and only when true; the default is quiet. */
    suspend fun endLink(
        id: String,
        tellHelper: Boolean,
    ): ApiResult<Unit>

    suspend fun requestScope(
        idempotencyKey: String,
        id: String,
        scope: String,
    ): ApiResult<Unit>

    suspend fun accessLog(limit: Int): ApiResult<List<AccessEntryDto>>

    // --- suggestions ---
    suspend fun createProposal(
        idempotencyKey: String,
        linkId: String,
        body: ProposalBody,
    ): ApiResult<ProposalDto>

    suspend fun linkProposals(linkId: String): ApiResult<List<ProposalDto>>

    suspend fun withdrawProposal(id: String): ApiResult<Unit>

    suspend fun ownerProposals(): ApiResult<List<ProposalDto>>

    suspend fun acceptProposal(
        idempotencyKey: String,
        id: String,
    ): ApiResult<AcceptedProposalDto>

    suspend fun declineProposal(
        idempotencyKey: String,
        id: String,
    ): ApiResult<Unit>

    suspend fun helperRoutines(linkId: String): ApiResult<List<RoutineDto>>

    suspend fun setHelperRoutineEnabled(
        linkId: String,
        routineId: String,
        enabled: Boolean,
    ): ApiResult<RoutineDto>

    // --- digest, alerts, tasks (helper) ---
    suspend fun digestToday(linkId: String): ApiResult<DigestDto>

    suspend fun digests(
        linkId: String,
        limit: Int,
    ): ApiResult<List<DigestDto>>

    suspend fun alerts(
        linkId: String?,
        limit: Int,
    ): ApiResult<List<AlertDto>>

    suspend fun markAlertSeen(
        idempotencyKey: String,
        id: String,
    ): ApiResult<Unit>

    suspend fun helperTask(
        linkId: String,
        taskId: String,
    ): ApiResult<HelperTaskDto>

    // --- help ---
    suspend fun askHelp(
        idempotencyKey: String,
        body: AskHelpBody,
    ): ApiResult<HelpSentDto>

    suspend fun myHelp(): ApiResult<List<HelpDto>>

    suspend fun closeHelp(
        idempotencyKey: String,
        id: String,
    ): ApiResult<Unit>

    suspend fun helperHelp(includeClosed: Boolean): ApiResult<List<HelpDto>>

    suspend fun replyHelp(
        idempotencyKey: String,
        id: String,
        text: String,
    ): ApiResult<HelpReplySentDto>

    suspend fun replyHelpVoice(
        idempotencyKey: String,
        id: String,
        audio: ByteArray,
        mimeType: String,
    ): ApiResult<HelpReplySentDto>

    suspend fun sos(idempotencyKey: String): ApiResult<SosDto>

    // --- simple mode ---
    suspend fun meUi(): ApiResult<MeUiDto>

    suspend fun setMeUi(body: MeUiBody): ApiResult<MeUiDto>
}

// Every field but an id is optional, and enum-like values stay strings: the mapping to the app's types handles a
// value it does not know (a new state, scope, alert or digest item kind) without failing the whole answer.

@Serializable
internal data class InviteBody(
    @SerialName("accept_terms_version") val acceptTermsVersion: String,
)

@Serializable
internal data class InviteDto(
    val id: String,
    val code: String? = null,
    val qr: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("qr_expires_at") val qrExpiresAt: String? = null,
)

/** Exactly one of [qr] and [code] is sent. */
@Serializable
internal data class RedeemBody(
    val qr: String? = null,
    val code: String? = null,
)

@Serializable
internal data class RedeemDto(
    val link: LinkDto,
    val consent: ConsentDto? = null,
)

@Serializable
internal data class ConsentDto(
    val version: String? = null,
    @SerialName("scopes_default") val scopesDefault: List<String> = emptyList(),
    @SerialName("scopes_available") val scopesAvailable: List<String> = emptyList(),
    val always: List<String> = emptyList(),
)

@Serializable
internal data class SignedScopesBody(
    val scopes: List<String>,
    val label: String? = null,
    @SerialName("consent_version") val consentVersion: String,
    @SerialName("device_id") val deviceId: String,
    val signature: String,
)

@Serializable
internal data class LinksDto(
    val links: List<LinkDto> = emptyList(),
)

@Serializable
internal data class LinkDto(
    val id: String,
    val role: String? = null,
    val state: String? = null,
    val method: String? = null,
    val other: OtherPersonDto? = null,
    val label: String? = null,
    val scopes: List<String> = emptyList(),
    @SerialName("digest_time") val digestTime: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("accepted_at") val acceptedAt: String? = null,
    @SerialName("cooling_until") val coolingUntil: String? = null,
    @SerialName("undo_until") val undoUntil: String? = null,
    @SerialName("reconsent_due") val reconsentDue: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    /** Scope names, or objects with a "scope" field: either is read. */
    @SerialName("scope_requests") val scopeRequests: List<JsonElement> = emptyList(),
)

@Serializable
internal data class OtherPersonDto(
    val name: String? = null,
    @SerialName("phone_last4") val phoneLast4: String? = null,
    @SerialName("member_since") val memberSince: String? = null,
)

/** Null fields are left out of the request. */
@Serializable
internal data class LinkChangesBody(
    val scopes: List<String>? = null,
    val label: String? = null,
    @SerialName("digest_time") val digestTime: String? = null,
    @SerialName("consent_version") val consentVersion: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    val signature: String? = null,
)

@Serializable
internal data class EndLinkBody(
    @SerialName("tell_helper") val tellHelper: Boolean,
)

@Serializable
internal data class ReconsentBody(
    val keep: Boolean,
)

@Serializable
internal data class ScopeRequestBody(
    val scope: String,
)

@Serializable
internal data class AccessLogDto(
    val entries: List<AccessEntryDto> = emptyList(),
)

@Serializable
internal data class AccessEntryDto(
    @SerialName("link_id") val linkId: String? = null,
    val helper: String? = null,
    val what: String? = null,
    @SerialName("ref_id") val refId: String? = null,
    val at: String? = null,
)

@Serializable
internal data class ProposalBody(
    val kind: String,
    val title: String,
    val prompt: String,
    val schedule: ScheduleDto? = null,
)

@Serializable
internal data class ProposalsDto(
    val proposals: List<ProposalDto> = emptyList(),
)

@Serializable
internal data class ProposalDto(
    val id: String,
    @SerialName("link_id") val linkId: String? = null,
    val from: String? = null,
    val kind: String? = null,
    val title: String? = null,
    val prompt: String? = null,
    val schedule: ScheduleDto? = null,
    val state: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
internal data class AcceptedProposalDto(
    val routine: RoutineDto? = null,
    @SerialName("chat_id") val chatId: String? = null,
)

@Serializable
internal data class EnabledOnlyBody(
    val enabled: Boolean,
)

@Serializable
internal data class DigestsDto(
    val digests: List<DigestDto> = emptyList(),
)

@Serializable
internal data class DigestDto(
    val id: String? = null,
    @SerialName("link_id") val linkId: String? = null,
    val day: String? = null,
    val items: List<DigestItemDto> = emptyList(),
)

/** One line of a digest. Which fields are set depends on [kind]; an unknown kind is skipped by the app. */
@Serializable
internal data class DigestItemDto(
    val kind: String? = null,
    val category: String? = null,
    val state: String? = null,
    val at: String? = null,
    val since: String? = null,
    val routine: Boolean? = null,
    @SerialName("suggested_by_you") val suggestedByYou: Boolean? = null,
    @SerialName("task_id") val taskId: String? = null,
    val site: String? = null,
    /** A checked amount such as "₹299"; read as any JSON value so a number does not lose the whole digest. */
    val total: JsonElement? = null,
    val goal: String? = null,
    @SerialName("scam_type") val scamType: String? = null,
    val count: Int? = null,
    val answered: Int? = null,
)

@Serializable
internal data class AlertsDto(
    val alerts: List<AlertDto> = emptyList(),
)

@Serializable
internal data class AlertDto(
    val id: String,
    @SerialName("link_id") val linkId: String? = null,
    val kind: String? = null,
    @SerialName("ref_kind") val refKind: String? = null,
    @SerialName("ref_id") val refId: String? = null,
    val detail: AlertDetailDto? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("seen_at") val seenAt: String? = null,
)

@Serializable
internal data class AlertDetailDto(
    @SerialName("scam_type") val scamType: String? = null,
    val category: String? = null,
    @SerialName("help_id") val helpId: String? = null,
)

@Serializable
internal data class HelperTaskDto(
    val id: String,
    val state: String? = null,
    val category: String? = null,
    val site: String? = null,
    val goal: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val approval: HelperApprovalDto? = null,
)

@Serializable
internal data class HelperApprovalDto(
    val state: String? = null,
    val host: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    val quote: QuoteDto? = null,
)

@Serializable
internal data class AskHelpBody(
    val text: String? = null,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("link_id") val linkId: String? = null,
)

@Serializable
internal data class HelpSentDto(
    val id: String? = null,
    @SerialName("sent_to") val sentTo: Int? = null,
)

@Serializable
internal data class HelpListDto(
    val help: List<HelpDto> = emptyList(),
)

@Serializable
internal data class HelpDto(
    val id: String,
    @SerialName("link_id") val linkId: String? = null,
    val from: String? = null,
    val text: String? = null,
    @SerialName("task_id") val taskId: String? = null,
    val state: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val replies: List<HelpReplyDto> = emptyList(),
)

@Serializable
internal data class HelpReplyDto(
    val id: String? = null,
    val text: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val mine: Boolean? = null,
    /** Who wrote it, on the owner's list (the helper's name); absent on the helper's. */
    val from: String? = null,
)

@Serializable
internal data class HelpReplyBody(
    val text: String,
)

@Serializable
internal data class HelpReplySentDto(
    val id: String? = null,
    val text: String? = null,
)

@Serializable
internal data class SosDto(
    val alerted: Int? = null,
)

@Serializable
internal data class MeUiDto(
    @SerialName("ui_mode") val uiMode: String? = null,
    @SerialName("text_scale") val textScale: Double? = null,
)

@Serializable
internal data class MeUiBody(
    @SerialName("ui_mode") val uiMode: String? = null,
    @SerialName("text_scale") val textScale: Double? = null,
)

/** The `family` stream event: what changed, never the details. */
@Serializable
internal data class FamilyEventDto(
    val kind: String? = null,
    @SerialName("link_id") val linkId: String? = null,
    val id: String? = null,
)

/** Who wrote a stream `message` that is not Pambi's: a family helper's reply to a help request. */
@Serializable
internal data class MessageFromDto(
    val kind: String? = null,
    @SerialName("link_id") val linkId: String? = null,
    val name: String? = null,
)
