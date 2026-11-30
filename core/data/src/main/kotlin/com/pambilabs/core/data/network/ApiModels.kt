package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// INTERIM. Hand-written to match docs/app-api.md in PambiLabs-Backend until the OpenAPI spec exists and the
// client is generated from it (CLAUDE.md rule 3). Delete this file and PambiApi when that lands.
// Every field a newer backend may add is ignored (Json.ignoreUnknownKeys), and unknown enum-like strings stay
// strings so an old app never crashes on a new value.

@Serializable
internal data class PhoneBody(
    val phone: String,
)

@Serializable
internal data class VerifyBody(
    val phone: String,
    val code: String,
)

@Serializable
internal data class NameBody(
    val name: String,
)

@Serializable
internal data class PlaceBody(
    val label: String,
    val line: String,
    val city: String,
    val pincode: String,
    val lat: Double? = null,
    val lon: Double? = null,
)

@Serializable
internal data class PlaceDto(
    val id: String,
    val label: String,
    val line: String,
    val city: String,
    val pincode: String,
    val lat: Double? = null,
    val lon: Double? = null,
)

@Serializable
internal data class PlacesDto(
    val places: List<PlaceDto> = emptyList(),
)

@Serializable
internal data class SpokenDto(
    val id: String,
    /** Which chat the reply belongs to; absent for the original conversation. */
    val chat: String? = null,
)

@Serializable
internal data class StreamLinkDto(
    val url: String = "",
    val label: String = "",
    val kind: String = "",
    /** The merchant's Android app, for kind "app". */
    @SerialName("package") val appPackage: String? = null,
)

@Serializable
internal data class MeDto(
    val name: String = "",
)

@Serializable
internal data class ConsentsBody(
    val consents: List<String>,
    val version: String,
)

@Serializable
internal data class RefreshBody(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
internal data class TokensDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
internal data class DeviceBody(
    val platform: String,
    @SerialName("public_key") val publicKey: String,
)

@Serializable
internal data class DeviceDto(
    @SerialName("device_id") val deviceId: String,
)

@Serializable
internal data class MessageBody(
    val text: String,
    /** Saved files sent with the message; left out when there are none, for older servers. */
    val attachments: List<String>? = null,
)

@Serializable
internal data class DecideBody(
    val decision: String,
    @SerialName("device_id") val deviceId: String,
    val signature: String,
)

/** RFC 9457 problem document. [code] is stable; [detail] is a sentence, never parsed. */
@Serializable
internal data class ProblemDto(
    val code: String? = null,
    val detail: String? = null,
)

@Serializable
internal data class StreamMessageDto(
    val text: String = "",
    /** Which chat the reply belongs to; absent for the original conversation. */
    val chat: String? = null,
    /** A button to show under the message; absent on most. */
    val link: StreamLinkDto? = null,
    /** Asks for a one-time code or a site login in a secure box; absent on most. */
    val secret: StreamSecretDto? = null,
    /** The final page is ready for the user to review in the app; absent on most. */
    val review: StreamReviewDto? = null,
    /** The user is needed for a step on the page, in the app's own browser; absent on most. */
    val takeover: StreamReviewDto? = null,
    /** The task the reply is part of; absent from older backends and on replies outside a task. */
    @SerialName("task_id") val taskId: String? = null,
    /** The server saw an emergency in the user's message; the app shows its own card. Absent on most. */
    val emergency: StreamEmergencyDto? = null,
    /** Set when the words are not Pambi's: a family helper's reply to a help request. */
    val from: MessageFromDto? = null,
    @SerialName("help_id") val helpId: String? = null,
)

/**
 * One step of a task, from the stream's `step` event or `GET /v1/tasks/{id}/steps`. Every field is optional and
 * nullable and enum-like values stay strings: a step that cannot be placed (no task or seq) is dropped, and a kind
 * the app does not know is shown generically. `price` and `eta_min` are taken as any JSON value, since a number
 * where a string was expected must not lose the whole step.
 */
@Serializable
internal data class StepDto(
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("chat_id") val chatId: String? = null,
    val seq: Long? = null,
    val kind: String? = null,
    val status: String? = null,
    val site: String? = null,
    val sites: List<String>? = null,
    val query: String? = null,
    val text: String? = null,
    val price: JsonElement? = null,
    @SerialName("eta_min") val etaMinutes: JsonElement? = null,
    val action: String? = null,
    val reason: String? = null,
    val rule: String? = null,
    val waiting: String? = null,
    val at: String? = null,
    val portal: String? = null,
    val complete: Boolean? = null,
    val fields: List<FormFieldDto>? = null,
    val reference: String? = null,
    @SerialName("status_url") val statusUrl: String? = null,
)

@Serializable
internal data class FormFieldDto(
    val key: String? = null,
    val required: Boolean = false,
    val filled: Boolean = false,
    val value: String? = null,
)

@Serializable
internal data class StepsDto(
    val steps: List<StepDto> = emptyList(),
)

@Serializable
internal data class StreamReviewDto(
    @SerialName("task_id") val taskId: String = "",
    val host: String = "",
)

@Serializable
internal data class ReviewSessionDto(
    val url: String = "",
    val host: String = "",
    val cookies: List<ReviewCookieDto> = emptyList(),
    @SerialName("local_storage") val localStorage: Map<String, Map<String, String>> = emptyMap(),
    @SerialName("expires_at") val expiresAt: Double = 0.0,
    /** Set for a government portal: how its acknowledgement number and confirmation page read. */
    @SerialName("reference_pattern") val referencePattern: String? = null,
    @SerialName("receipt_pattern") val receiptPattern: String? = null,
    /** Fields Pambi typed on the page, filled in again once it loads. */
    val prefill: List<PrefillDto> = emptyList(),
)

/** `POST /v1/tasks/{id}/takeover-session`: the review pass plus what to do and the fields to fill in again. */
@Serializable
internal data class TakeoverSessionDto(
    val url: String = "",
    val host: String = "",
    val cookies: List<ReviewCookieDto> = emptyList(),
    @SerialName("local_storage") val localStorage: Map<String, Map<String, String>> = emptyMap(),
    @SerialName("expires_at") val expiresAt: Double = 0.0,
    val instruction: String = "",
    val prefill: List<PrefillDto> = emptyList(),
)

@Serializable
internal data class PrefillDto(
    val selector: String = "",
    val value: String = "",
)

/** `POST /v1/tasks/{id}/takeover-result`. Not a data class: it holds the site's session and must never be logged. */
@Serializable
internal class TakeoverResultBody(
    val url: String,
    val cookies: List<HandBackCookieDto>,
    @SerialName("local_storage") val localStorage: Map<String, Map<String, String>>,
) {
    override fun toString(): String = "TakeoverResultBody(cookies=${cookies.size})"
}

@Serializable
internal class HandBackCookieDto(
    val name: String,
    val value: String,
)

@Serializable
internal data class ReviewCookieDto(
    val name: String = "",
    val value: String = "",
    val domain: String = "",
    val path: String = "/",
    val secure: Boolean = false,
    @SerialName("http_only") val httpOnly: Boolean = false,
    @SerialName("same_site") val sameSite: String = "",
    val expires: Double = 0.0,
)

@Serializable
internal data class ReviewedBody(
    val outcome: String,
    /** A government form's acknowledgement number the app read on the portal's page; left out when none. */
    val reference: String? = null,
)

@Serializable
internal data class StreamSecretDto(
    @SerialName("task_id") val taskId: String = "",
    /** "otp" or "login". */
    val kind: String = "",
    val host: String = "",
)

@Serializable
internal data class SecretBody(
    val code: String? = null,
    val username: String? = null,
    val password: String? = null,
)

@Serializable
internal data class TaskDto(
    val id: String,
    val state: String = "",
    val goal: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    val waiting: WaitingDto? = null,
    val approval: ApprovalDto? = null,
)

@Serializable
internal data class WaitingDto(
    val kind: String = "",
    val question: String = "",
    val host: String = "",
)

@Serializable
internal data class ApprovalDto(
    val id: String,
    /** What the device signs (with the id and the decision). Reading it is what binds a signature to this quote. */
    val hash: String = "",
    val state: String = "",
    val host: String = "",
    val quote: QuoteDto = QuoteDto(),
)

@Serializable
internal data class QuoteDto(
    val title: String = "",
    val seller: String = "",
    val total: String = "",
    val details: String = "",
    val payment: String = "",
    val cancellation: String = "",
)
