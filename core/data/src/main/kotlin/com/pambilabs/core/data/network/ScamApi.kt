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

    /**
     * 202: Report it with Pambi (docs/app-api.md, `POST /v1/scam/check/{id}/report`). A task fills the official
     * form in its own chat and stops before Submit.
     */
    suspend fun reportScam(
        idempotencyKey: String,
        checkId: String,
        body: ScamReportBody,
    ): ApiResult<ScamReportDto>

    /** 200: one of the user's own checks from the last day, as answered (`GET /v1/scam/check/{id}`); 404 when gone. */
    suspend fun scamCheck(checkId: String): ApiResult<ScamCheckDto>
}

@Serializable
internal data class ScamReportBody(
    val portal: String,
    val details: ScamReportDetailsBody,
)

@Serializable
internal data class ScamReportDetailsBody(
    val medium: String,
    val sender: String? = null,
    val links: List<String> = emptyList(),
    @SerialName("received_on") val receivedOn: String? = null,
    val description: String,
    @SerialName("money_lost") val moneyLost: Boolean = false,
    val amount: String? = null,
    @SerialName("transaction_id") val transactionId: String? = null,
    @SerialName("file_id") val fileId: String? = null,
)

@Serializable
internal data class ScamReportDto(
    @SerialName("chat_id") val chatId: String? = null,
    val portal: String? = null,
    val assisted: Boolean? = null,
    @SerialName("call_1930_first") val call1930First: Boolean? = null,
)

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
