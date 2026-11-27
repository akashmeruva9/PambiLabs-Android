package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * INTERIM hand-written client for "Scam Shield: is this a scam?" in docs/app-api.md. The answer comes back in the
 * response; its spoken summary is fetched like any spoken reply ([PambiApi.spokenReply]).
 */
internal interface ScamApi {
    /** 200 with the verdict. A model outage is not an error: the answer then has `degraded` set. */
    suspend fun checkScam(
        idempotencyKey: String,
        body: ScamCheckBody,
    ): ApiResult<ScamCheckDto>
}

@Serializable
internal data class ScamCheckBody(
    val text: String? = null,
    val image: ScamImageBody? = null,
    val source: String,
    val language: String? = null,
    val speak: Boolean = false,
)

@Serializable
internal data class ScamImageBody(
    val mime: String,
    val data: String,
)

// Every field is optional so a newer or partial answer never fails to parse; verdict, scam_type and action kinds
// stay strings, and the mapping to the app's types treats unknown values safely (an unknown verdict is shown as
// "suspicious", an unknown action kind is left out).

@Serializable
internal data class ScamCheckDto(
    @SerialName("check_id") val checkId: String? = null,
    val verdict: String? = null,
    @SerialName("scam_type") val scamType: String? = null,
    val reasons: List<ScamReasonDto> = emptyList(),
    val actions: List<ScamActionDto> = emptyList(),
    @SerialName("spoken_summary") val spokenSummary: String? = null,
    val language: String? = null,
    val found: ScamFoundDto? = null,
    val degraded: Boolean? = null,
    val disclaimer: String? = null,
    @SerialName("audio_id") val audioId: String? = null,
)

@Serializable
internal data class ScamReasonDto(
    val code: String? = null,
    val text: String? = null,
)

@Serializable
internal data class ScamActionDto(
    val id: String? = null,
    val kind: String? = null,
    val label: String? = null,
    val target: String? = null,
)

@Serializable
internal data class ScamFoundDto(
    val links: List<String> = emptyList(),
    val numbers: List<String> = emptyList(),
    @SerialName("upi_ids") val upiIds: List<String> = emptyList(),
)
