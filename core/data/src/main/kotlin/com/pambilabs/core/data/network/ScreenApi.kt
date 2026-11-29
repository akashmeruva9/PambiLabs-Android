package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * INTERIM hand-written client for the "Screen help (Pambi Bubble)" part of docs/app-api.md. One picture of the
 * screen and the user's question go up; a spoken answer and where to tap come back. Nothing is kept by the server.
 */
internal interface ScreenApi {
    /** POST /v1/screen/ask, multipart. [audio] and its type go together, or both are null. */
    suspend fun askScreen(
        idempotencyKey: String,
        meta: ScreenMetaBody,
        image: ByteArray,
        imageMime: String,
        audio: ByteArray?,
        audioMime: String?,
        /** The phone's own reading of the screen, as JSON lines ({"t", "b"}); null to send none. */
        ocrJson: String? = null,
    ): ApiResult<ScreenAnswerDto>

    /** POST /v1/screen/warm: the user started speaking; the server opens its connections now. Best effort. */
    suspend fun warmScreen(): ApiResult<Unit>

    /** DELETE /v1/screen/sessions/{id}: forget the session's turns now. */
    suspend fun endScreenSession(id: String): ApiResult<Unit>

    /** POST /v1/me/consents/withdraw. */
    suspend fun withdrawConsents(types: List<String>): ApiResult<Unit>
}

@Serializable
internal data class ScreenMetaBody(
    val action: String,
    @SerialName("session_id") val sessionId: String? = null,
    val text: String? = null,
    val language: String? = null,
    @SerialName("target_language") val targetLanguage: String? = null,
    val screen: ScreenSizeDto? = null,
    @SerialName("image_scale") val imageScale: Double? = null,
)

@Serializable
internal data class ScreenSizeDto(
    @SerialName("width_px") val widthPx: Int,
    @SerialName("height_px") val heightPx: Int,
    val rotation: Int,
)

@Serializable
internal data class WithdrawBody(
    val consents: List<String>,
)

// The answer. Everything but the session is optional and enum-like values stay strings, so a newer backend can
// add fields and values without breaking an older app.

@Serializable
internal data class ScreenAnswerDto(
    @SerialName("session_id") val sessionId: String = "",
    val turn: Int = 0,
    val heard: String? = null,
    val language: String? = null,
    val screen: ScreenInfoDto? = null,
    val answer: AnswerDto? = null,
    val guide: GuideDto? = null,
    val caution: CautionDto? = null,
    val handoff: HandoffDto? = null,
    val scam: ScreenScamDto? = null,
    @SerialName("open_app") val openApp: OpenAppDto? = null,
)

@Serializable
internal data class OpenAppDto(
    val name: String = "",
    @SerialName("package") val packageName: String = "",
)

@Serializable
internal data class OcrLineDto(
    val t: String,
    val b: List<Float>,
)

@Serializable
internal data class ScreenInfoDto(
    val kind: String? = null,
    val readable: Boolean? = null,
    val sensitive: String? = null,
)

@Serializable
internal data class AnswerDto(
    val text: String? = null,
    val audio: AudioRefDto? = null,
    /** The spoken answer in pieces (caution, first sentence, the rest), played in order. */
    @SerialName("audio_parts") val audioParts: List<AudioRefDto> = emptyList(),
)

@Serializable
internal data class AudioRefDto(
    val id: String = "",
    val mime: String? = null,
)

@Serializable
internal data class GuideDto(
    val steps: List<StepGuideDto> = emptyList(),
    @SerialName("more_steps") val moreSteps: Boolean? = null,
)

@Serializable
internal data class StepGuideDto(
    val n: Int? = null,
    val say: String? = null,
    val target: TargetDto? = null,
    @SerialName("final_action") val finalAction: Boolean? = null,
    val gesture: String? = null,
    /** The step's line spoken in the session's language and voice. */
    val audio: AudioRefDto? = null,
)

@Serializable
internal data class TargetDto(
    val box: List<Double> = emptyList(),
    val label: String? = null,
    val confidence: Double? = null,
)

@Serializable
internal data class CautionDto(
    val kind: String? = null,
    val say: String? = null,
)

@Serializable
internal data class HandoffDto(
    @SerialName("suggested_goal") val suggestedGoal: String? = null,
)

@Serializable
internal data class ScreenScamDto(
    val available: Boolean? = null,
    val verdict: String? = null,
    @SerialName("scam_type") val scamType: String? = null,
    val reasons: List<ScreenScamReasonDto> = emptyList(),
    val actions: List<ScreenScamActionDto> = emptyList(),
    val degraded: Boolean? = null,
    @SerialName("check_id") val checkId: String? = null,
)

@Serializable
internal data class ScreenScamReasonDto(
    val code: String? = null,
    val text: String? = null,
)

@Serializable
internal data class ScreenScamActionDto(
    val id: String? = null,
    val kind: String? = null,
    val label: String? = null,
    val target: String? = null,
)
