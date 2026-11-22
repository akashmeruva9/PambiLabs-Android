package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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

@Serializable
internal data class UpiBody(
    @SerialName("upi_id") val upiId: String,
    val app: String,
)

/** The saved UPI ID, masked by the backend ("as•••@ybl"): the app never gets the whole ID back. */
@Serializable
internal data class UpiDto(
    val saved: Boolean = false,
    @SerialName("upi_id") val upiId: String = "",
    val app: String = "",
)
