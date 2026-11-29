package com.pambilabs.core.data.screen

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.AudioRefDto
import com.pambilabs.core.data.network.OcrLineDto
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.ScreenAnswerDto
import com.pambilabs.core.data.network.ScreenApi
import com.pambilabs.core.data.network.ScreenMetaBody
import com.pambilabs.core.data.network.ScreenScamActionDto
import com.pambilabs.core.data.network.ScreenScamDto
import com.pambilabs.core.data.network.ScreenSizeDto
import com.pambilabs.core.data.network.StepGuideDto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.net.URI
import javax.inject.Inject

internal class BackendScreenHelpRepository
    @Inject
    constructor(
        private val api: ScreenApi,
        private val pambi: PambiApi,
    ) : ScreenHelpRepository {
        override suspend fun ask(
            idempotencyKey: String,
            question: ScreenQuestion,
        ): ScreenResult<ScreenAnswer> {
            val pic = question.picture
            val meta =
                ScreenMetaBody(
                    action = question.action.wire,
                    sessionId = question.sessionId,
                    text =
                        question.text
                            ?.trim()
                            ?.ifEmpty { null }
                            ?.take(MAX_TEXT),
                    language = question.language,
                    targetLanguage = question.targetLanguage,
                    screen = ScreenSizeDto(pic.screen.widthPx, pic.screen.heightPx, pic.screen.rotation),
                    imageScale = pic.scale,
                )
            return when (
                val r =
                    api.askScreen(
                        idempotencyKey,
                        meta,
                        pic.jpeg,
                        JPEG,
                        question.audio?.bytes,
                        question.audio?.mimeType,
                        ocrJson(question.ocr),
                    )
            ) {
                is ApiResult.Ok -> ScreenResult.Success(r.value.toAnswer())
                is ApiResult.Failure -> ScreenResult.Failure(errorFor(r.status, r.code))
                ApiResult.Offline -> ScreenResult.Failure(ScreenError.Network)
                ApiResult.SignedOut -> ScreenResult.Failure(ScreenError.SignedOut)
            }
        }

        override suspend fun audio(ref: SpokenAnswerRef): ScreenResult<AnswerAudio> =
            when (val r = pambi.spokenReply(ref.id)) {
                is ApiResult.Ok -> ScreenResult.Success(AnswerAudio(r.value.bytes, r.value.mimeType))
                is ApiResult.Failure -> ScreenResult.Failure(errorFor(r.status, r.code))
                ApiResult.Offline -> ScreenResult.Failure(ScreenError.Network)
                ApiResult.SignedOut -> ScreenResult.Failure(ScreenError.SignedOut)
            }

        override suspend fun warm() {
            api.warmScreen()
        }

        override suspend fun endSession(sessionId: String) {
            api.endScreenSession(sessionId)
        }

        override suspend fun grantConsent(): ScreenResult<Unit> =
            pambi
                .recordConsents(listOf(ScreenHelpRepository.CONSENT), ScreenHelpRepository.CONSENT_VERSION)
                .toUnit()

        override suspend fun withdrawConsent(): ScreenResult<Unit> =
            api.withdrawConsents(listOf(ScreenHelpRepository.CONSENT)).toUnit()

        private fun ApiResult<Unit>.toUnit(): ScreenResult<Unit> =
            when (this) {
                is ApiResult.Ok -> ScreenResult.Success(Unit)
                is ApiResult.Failure -> ScreenResult.Failure(errorFor(status, code))
                ApiResult.Offline -> ScreenResult.Failure(ScreenError.Network)
                ApiResult.SignedOut -> ScreenResult.Failure(ScreenError.SignedOut)
            }

        private companion object {
            const val JPEG = "image/jpeg"
            const val MAX_TEXT = 1000
        }
    }

internal fun errorFor(
    status: Int,
    code: String?,
): ScreenError =
    when {
        code == "consent_required" || status == 403 -> ScreenError.ConsentNeeded
        code == "screen_not_heard" || status == 422 -> ScreenError.NotHeard
        code == "screen_session_not_found" || status == 404 -> ScreenError.SessionGone
        status == 413 -> ScreenError.TooLarge
        status == 429 -> ScreenError.RateLimited
        status == 401 -> ScreenError.SignedOut
        status == 503 || status == 504 || status >= 500 -> ScreenError.Unavailable
        else -> ScreenError.Unknown
    }

internal fun ScreenAnswerDto.toAnswer(): ScreenAnswer {
    val info = screen
    return ScreenAnswer(
        sessionId = sessionId,
        turn = turn,
        heard = heard?.ifBlank { null },
        language = language,
        screen =
            ScreenInfo(
                kind = info?.kind ?: "other",
                readable = info?.readable ?: true,
                sensitive = sensitivityOf(info?.sensitive),
            ),
        text = answer?.text.orEmpty(),
        audio = answer?.audio?.toRef(),
        audioParts =
            answer
                ?.audioParts
                .orEmpty()
                .mapNotNull { it.toRef() }
                .ifEmpty { listOfNotNull(answer?.audio?.toRef()) },
        steps =
            guide
                ?.steps
                .orEmpty()
                .take(MAX_STEPS)
                .mapIndexedNotNull { i, s -> s.toStep(i + 1) },
        moreSteps = guide?.moreSteps ?: false,
        openApp =
            openApp
                ?.takeIf { it.packageName.matches(PACKAGE_NAME) }
                ?.let { OpenApp(it.name.ifBlank { it.packageName }, it.packageName) },
        caution = caution?.say?.takeIf { it.isNotBlank() }?.let { Caution(cautionKindOf(caution.kind), it) },
        suggestedGoal = handoff?.suggestedGoal?.trim()?.ifEmpty { null },
        scam = scam?.toScam(),
    )
}

private const val MAX_STEPS = 15
private val PACKAGE_NAME = Regex("^[a-zA-Z][\\w]*(\\.[a-zA-Z_][\\w]*)+$")
private const val MAX_OCR_LINES = 120
private val ocrFormat = Json

/** The lines the phone read, for the "ocr" part; null when there are none. */
internal fun ocrJson(lines: List<OcrLine>): String? =
    lines
        .take(MAX_OCR_LINES)
        .filter { it.text.isNotBlank() }
        .map { OcrLineDto(it.text.take(MAX_OCR_TEXT), listOf(it.box.left, it.box.top, it.box.right, it.box.bottom)) }
        .takeIf { it.isNotEmpty() }
        ?.let { ocrFormat.encodeToString(ListSerializer(OcrLineDto.serializer()), it) }

private const val MAX_OCR_TEXT = 300

private fun StepGuideDto.toStep(fallbackN: Int): GuideStep? {
    val words = say?.trim().orEmpty()
    if (words.isEmpty()) return null
    val t = target
    val box = t?.box
    val guideTarget =
        if (box != null && box.size == 4) {
            val l = box[0].toFloat().coerceIn(0f, 1f)
            val tp = box[1].toFloat().coerceIn(0f, 1f)
            val r = box[2].toFloat().coerceIn(0f, 1f)
            val b = box[3].toFloat().coerceIn(0f, 1f)
            if (r > l && b > tp) {
                GuideTarget(NormBox(l, tp, r, b), t.label.orEmpty(), (t.confidence ?: 0.0).toFloat())
            } else {
                null
            }
        } else {
            null
        }
    return GuideStep(
        n = n ?: fallbackN,
        say = words,
        target = guideTarget,
        finalAction = finalAction ?: false,
        gesture = GuideGesture.from(gesture),
        audio = audio?.toRef(),
    )
}

private fun AudioRefDto.toRef(): SpokenAnswerRef? =
    id.takeIf { it.isNotBlank() }?.let {
        SpokenAnswerRef(
            it,
            mime ?: "audio/mpeg",
        )
    }

internal fun sensitivityOf(value: String?): Sensitivity =
    when (value) {
        null, "", "none" -> Sensitivity.None
        "otp" -> Sensitivity.Otp
        "password" -> Sensitivity.Password
        "pin" -> Sensitivity.Pin
        "card" -> Sensitivity.Card
        "aadhaar" -> Sensitivity.Aadhaar
        else -> Sensitivity.Other
    }

private fun cautionKindOf(value: String?): CautionKind =
    when (value) {
        "final_step" -> CautionKind.FinalStep
        "sensitive_input" -> CautionKind.SensitiveInput
        "scam_suspected" -> CautionKind.ScamSuspected
        "unsure" -> CautionKind.Unsure
        else -> CautionKind.Other
    }

private fun ScreenScamDto.toScam(): ScamCheck =
    ScamCheck(
        available = available ?: false,
        verdict =
            when (verdict) {
                "likely_scam" -> ScamVerdict.LikelyScam

                "no_signs" -> ScamVerdict.NoSigns

                // "suspicious", and any value this app does not know yet: never shown as reassuring.
                else -> ScamVerdict.Suspicious
            },
        scamType = scamType?.ifBlank { null },
        reasons =
            reasons.mapNotNull { r ->
                r.text
                    ?.trim()
                    ?.ifEmpty { null }
                    ?.let { ScamReason(r.code.orEmpty(), it) }
            },
        actions = actions.mapNotNull { it.toAction() },
        degraded = degraded ?: false,
        checkId = checkId?.trim()?.takeIf { it.isNotEmpty() && (available ?: false) },
    )

private fun ScreenScamActionDto.toAction(): ScamAction? {
    val words = label?.trim().orEmpty()
    if (words.isEmpty()) return null
    val k =
        when (kind) {
            "call" -> ScamActionKind.Call
            "open_url" -> ScamActionKind.OpenUrl
            "advice" -> ScamActionKind.Advice
            else -> ScamActionKind.Other
        }
    val allowed =
        when (k) {
            ScamActionKind.Call -> target?.takeIf { it in ALLOWED_CALLS }
            ScamActionKind.OpenUrl -> target?.takeIf { allowedUrl(it) }
            else -> null
        }
    // A call or link we may not open is still shown, as plain advice.
    val shownKind =
        if ((k == ScamActionKind.Call || k == ScamActionKind.OpenUrl) &&
            allowed == null
        ) {
            ScamActionKind.Advice
        } else {
            k
        }
    return ScamAction(id = id.orEmpty(), kind = shownKind, label = words, target = allowed)
}

private val ALLOWED_CALLS = setOf("tel:1930", "tel:112")
private val ALLOWED_HOSTS = setOf("cybercrime.gov.in", "sancharsaathi.gov.in")

/** Only the official reporting sites, over https. Anything a model or a message could slip in is refused. */
internal fun allowedUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" && uri.userInfo == null && uri.port == -1 &&
        ALLOWED_HOSTS.any { host == it || host == "www.$it" }
}
