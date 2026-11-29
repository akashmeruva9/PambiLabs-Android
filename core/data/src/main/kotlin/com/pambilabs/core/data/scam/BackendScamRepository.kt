package com.pambilabs.core.data.scam

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ConnectionsApi
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.ScamActionDto
import com.pambilabs.core.data.network.ScamApi
import com.pambilabs.core.data.network.ScamCheckBody
import com.pambilabs.core.data.network.ScamCheckDto
import com.pambilabs.core.data.network.ScamImageBody
import com.pambilabs.core.data.network.ScamReportBody
import com.pambilabs.core.data.network.ScamReportDetailsBody
import java.net.URI
import java.util.Base64
import javax.inject.Inject

internal class BackendScamRepository
    @Inject
    constructor(
        private val api: ScamApi,
        private val pambi: PambiApi,
        private val files: ConnectionsApi,
    ) : ScamRepository {
        override suspend fun check(
            idempotencyKey: String,
            text: String?,
            image: ScamImage?,
            source: ScamSource,
            language: String?,
            speak: Boolean,
        ): ScamResult<ScamCheck> {
            val body =
                ScamCheckBody(
                    text = text?.trim()?.takeIf { it.isNotEmpty() },
                    image = image?.let { ScamImageBody(it.mimeType, Base64.getEncoder().encodeToString(it.bytes)) },
                    source = source.wire,
                    language = language,
                    speak = speak,
                )
            return when (val r = api.checkScam(idempotencyKey, body)) {
                is ApiResult.Ok -> ScamResult.Success(r.value.toCheck())
                is ApiResult.Failure -> ScamResult.Failure(errorFor(r.status))
                ApiResult.Offline -> ScamResult.Failure(ScamError.Network)
                ApiResult.SignedOut -> ScamResult.Failure(ScamError.SignedOut)
            }
        }

        override suspend fun recent(checkId: String): ScamResult<ScamCheck> =
            when (val r = api.scamCheck(checkId)) {
                is ApiResult.Ok -> ScamResult.Success(r.value.toCheck())
                is ApiResult.Failure -> ScamResult.Failure(errorFor(r.status))
                ApiResult.Offline -> ScamResult.Failure(ScamError.Network)
                ApiResult.SignedOut -> ScamResult.Failure(ScamError.SignedOut)
            }

        override suspend fun report(
            idempotencyKey: String,
            checkId: String,
            request: ScamReportRequest,
            screenshot: ScamImage?,
        ): ScamReportResult {
            // The portals take a JPEG or PNG only, within their size limit; anything else is left for the task to ask.
            val attach =
                screenshot?.takeIf {
                    it.mimeType in SCREENSHOT_TYPES && it.bytes.size <= request.portal.maxScreenshot
                }
            val fileId =
                if (attach == null) {
                    null
                } else {
                    val ext = if (attach.mimeType == "image/png") "png" else "jpg"
                    when (
                        val r =
                            files.uploadFile(
                                "$idempotencyKey-file",
                                "scam-screenshot.$ext",
                                SCREENSHOT_LABEL,
                                attach.mimeType,
                                attach.bytes,
                            )
                    ) {
                        is ApiResult.Ok -> r.value.id
                        ApiResult.Offline -> return ScamReportResult.Failed(ScamReportError.Network)
                        ApiResult.SignedOut -> return ScamReportResult.Failed(ScamReportError.SignedOut)
                        is ApiResult.Failure -> null // the report still goes; the task asks for a file
                    }
                }
            val body =
                ScamReportBody(
                    portal = request.portal.wire,
                    details =
                        ScamReportDetailsBody(
                            medium = request.medium.wire,
                            sender = request.sender.trim().takeIf { it.isNotEmpty() },
                            links = listOfNotNull(request.link.trim().takeIf { it.isNotEmpty() }),
                            receivedOn = request.receivedOn,
                            description = request.description.trim(),
                            moneyLost = request.moneyLost,
                            amount = request.amount.trim().takeIf { request.moneyLost && it.isNotEmpty() },
                            transactionId =
                                request.transactionId.trim().takeIf { request.moneyLost && it.isNotEmpty() },
                            fileId = fileId,
                        ),
                )
            return when (val r = api.reportScam(idempotencyKey, checkId, body)) {
                is ApiResult.Ok -> {
                    val chat = r.value.chatId
                    if (chat.isNullOrBlank()) {
                        ScamReportResult.Failed(ScamReportError.Server)
                    } else {
                        ScamReportResult.Started(
                            ScamReportStarted(
                                chatId = chat,
                                assisted = r.value.assisted ?: (request.portal != ScamReportPortal.NcrpComplaint),
                                call1930First = r.value.call1930First == true || request.moneyLost,
                            ),
                        )
                    }
                }

                is ApiResult.Failure -> {
                    ScamReportResult.Failed(reportErrorFor(r.status, r.code))
                }

                ApiResult.Offline -> {
                    ScamReportResult.Failed(ScamReportError.Network)
                }

                ApiResult.SignedOut -> {
                    ScamReportResult.Failed(ScamReportError.SignedOut)
                }
            }
        }

        override suspend fun audio(audioId: String): ScamAudio? =
            when (val r = pambi.spokenReply(audioId)) {
                is ApiResult.Ok -> ScamAudio(r.value.bytes, r.value.mimeType)
                else -> null
            }
    }

private const val TOO_MANY = 429
private const val TOO_LARGE = 413
private const val UNSUPPORTED = 415
private const val UNREADABLE = 422

private val SCREENSHOT_TYPES = setOf("image/jpeg", "image/png")
private const val SCREENSHOT_LABEL = "Scam screenshot"
private const val NOT_FOUND = 404

internal fun reportErrorFor(
    status: Int,
    code: String?,
): ScamReportError =
    when {
        code == "money_lost_use_1930" -> ScamReportError.MoneyLost
        code == "too_old" -> ScamReportError.TooOld
        status == NOT_FOUND -> ScamReportError.CheckExpired
        status == TOO_MANY -> ScamReportError.TooMany
        status in CLIENT_ERRORS -> ScamReportError.Invalid
        else -> ScamReportError.Server
    }

private val CLIENT_ERRORS = 400..499

internal fun errorFor(status: Int): ScamError =
    when (status) {
        TOO_MANY -> ScamError.TooMany
        TOO_LARGE -> ScamError.TooLarge
        UNSUPPORTED, UNREADABLE -> ScamError.BadImage
        else -> ScamError.Server
    }

internal fun ScamCheckDto.toCheck(): ScamCheck =
    ScamCheck(
        checkId = checkId.orEmpty(),
        verdict = verdictOf(verdict),
        scamType = scamType.orEmpty(),
        reasons =
            reasons.mapNotNull { r ->
                r.text?.takeIf { it.isNotBlank() }?.let { ScamReason(r.code.orEmpty(), it) }
            },
        actions = actions.mapNotNull { it.toAction() },
        spokenSummary = spokenSummary.orEmpty(),
        language = language.orEmpty(),
        foundLinks = found?.links.orEmpty(),
        foundNumbers = found?.numbers.orEmpty(),
        foundUpiIds = found?.upiIds.orEmpty(),
        degraded = degraded == true,
        disclaimer = disclaimer.orEmpty(),
        audioId = audioId?.takeIf { it.isNotBlank() },
    )

/** "safe" or anything unknown reads as suspicious: the app never reassures more than the backend meant. */
internal fun verdictOf(wire: String?): ScamVerdict =
    when (wire) {
        "likely_scam" -> ScamVerdict.LikelyScam
        "no_signs" -> ScamVerdict.NoSigns
        else -> ScamVerdict.Suspicious
    }

// The only numbers and sites a verdict card may send the user to (docs/scam.md). The backend already picks
// from this list; checking again here means a bad answer can never make the app dial or open anything else.
private val ALLOWED_NUMBERS = setOf("1930", "112")
private val ALLOWED_HOSTS = setOf("cybercrime.gov.in", "sancharsaathi.gov.in")

internal fun ScamActionDto.toAction(): ScamAction? {
    val label = label?.takeIf { it.isNotBlank() } ?: return null
    val id = id.orEmpty()
    return when (kind) {
        "advice" -> {
            ScamAction(id, ScamActionKind.Advice, label, null)
        }

        "guide" -> {
            ScamAction(id, ScamActionKind.Guide, label, null)
        }

        "call" -> {
            val number = target?.removePrefix("tel:")?.takeIf { target.startsWith("tel:") }
            if (number in ALLOWED_NUMBERS) ScamAction(id, ScamActionKind.Call, label, "tel:$number") else null
        }

        "open_url" -> {
            if (allowedLink(target)) ScamAction(id, ScamActionKind.OpenUrl, label, target) else null
        }

        else -> {
            null
        } // family_alert (not linked yet) and kinds this app does not know
    }
}

private fun allowedLink(target: String?): Boolean {
    val uri = runCatching { URI(target ?: return false) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" && (host in ALLOWED_HOSTS || ALLOWED_HOSTS.any { host.endsWith(".$it") })
}
