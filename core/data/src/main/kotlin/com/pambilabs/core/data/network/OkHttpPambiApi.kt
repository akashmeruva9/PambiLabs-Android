package com.pambilabs.core.data.network

import com.pambilabs.core.data.location.DeviceLocation
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.session.StoredSession
import com.pambilabs.core.database.DEFAULT_CHAT_ID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Talks to the backend over HTTPS. Signed-in calls carry the access token; on a 401 the session is refreshed
 * once (one refresh at a time, the new tokens saved before they are used) and the call repeated. The backend
 * treats a refresh token used twice as theft and ends the session, so refreshing is never done concurrently
 * and never retried blindly.
 */
internal class OkHttpPambiApi(
    private val client: OkHttpClient,
    private val streamClient: OkHttpClient,
    private val baseUrl: HttpUrl,
    private val sessions: SessionStore,
    private val json: Json,
    private val onSignedOut: suspend () -> Unit,
) : PambiApi,
    ConnectionsApi,
    BillsApi,
    RoutinesApi,
    ScamApi,
    ScreenApi,
    HealthApi,
    FamilyApi {
    private val refreshLock = Mutex()

    override suspend fun requestOtp(phoneE164: String): ApiResult<Unit> =
        open(post("v1/auth/otp/request", json.encode(PhoneBody.serializer(), PhoneBody(phoneE164)))).discard()

    override suspend fun verifyOtp(
        phoneE164: String,
        code: String,
    ): ApiResult<TokensDto> =
        open(post("v1/auth/otp/verify", json.encode(VerifyBody.serializer(), VerifyBody(phoneE164, code))))
            .parse(TokensDto.serializer())

    override suspend fun registerDevice(publicKeyBase64: String): ApiResult<String> =
        signedIn { token ->
            post(
                "v1/devices",
                json.encode(DeviceBody.serializer(), DeviceBody("android", publicKeyBase64)),
                token,
            )
        }.parse(DeviceDto.serializer()).map { it.deviceId }

    override suspend fun revokeDevice(deviceId: String): ApiResult<Unit> =
        signedIn { token ->
            Request
                .Builder()
                .url(url("v1/devices/$deviceId"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        }.discard()

    override suspend fun saveName(name: String): ApiResult<Unit> =
        signedIn { token ->
            Request
                .Builder()
                .url(url("v1/me/name"))
                .header("Authorization", "Bearer $token")
                .put(json.encode(NameBody.serializer(), NameBody(name)))
                .build()
        }.discard()

    override suspend fun savePlace(
        label: String,
        line: String,
        city: String,
        pincode: String,
        location: DeviceLocation?,
    ): ApiResult<Unit> =
        signedIn { token ->
            val body = PlaceBody(label, line, city, pincode, location?.latitude, location?.longitude)
            post("v1/me/places", json.encode(PlaceBody.serializer(), body), token)
        }.discard()

    override suspend fun places(): ApiResult<List<PlaceDto>> =
        signedIn { token -> get("v1/me/places", token) }.parse(PlacesDto.serializer()).map { it.places }

    override suspend fun deletePlace(id: String): ApiResult<Unit> =
        signedIn { token ->
            Request
                .Builder()
                .url(url("v1/me/places/$id"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        }.discard()

    override suspend fun profileName(): ApiResult<String> =
        signedIn { token -> get("v1/me", token) }.parse(MeDto.serializer()).map { it.name }

    override suspend fun recordConsents(
        types: List<String>,
        version: String,
    ): ApiResult<Unit> =
        signedIn { token ->
            post("v1/me/consents", json.encode(ConsentsBody.serializer(), ConsentsBody(types, version)), token)
        }.discard()

    override suspend fun sendMessage(
        idempotencyKey: String,
        text: String,
        location: DeviceLocation?,
        chat: String,
        attachments: List<String>,
    ): ApiResult<Unit> =
        signedIn { token ->
            post(
                "v1/messages",
                json.encode(MessageBody.serializer(), MessageBody(text, attachments.ifEmpty { null })),
                token,
                idempotencyKey,
                location,
                chat,
            )
        }.discard()

    override suspend fun deleteChat(chat: String): ApiResult<Unit> =
        signedIn { token ->
            Request
                .Builder()
                .url(url("v1/chats/$chat"))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        }.discard()

    override suspend fun sendVoice(
        idempotencyKey: String,
        audio: ByteArray,
        mimeType: String,
        location: DeviceLocation?,
        chat: String,
        attachments: List<String>,
    ): ApiResult<Unit> =
        signedIn { token ->
            post("v1/voice", audio.toRequestBody(mimeType.toMediaType()), token, idempotencyKey, location, chat)
                .let { request ->
                    if (attachments.isEmpty()) {
                        request
                    } else {
                        request.newBuilder().header("X-Pambi-Attachments", attachments.joinToString(",")).build()
                    }
                }
        }.discard()

    override suspend fun spokenReply(id: String): ApiResult<SpokenAudio> =
        signedIn { token -> get("v1/audio/$id", token) }.audio()

    override suspend fun latestTask(chat: String): ApiResult<TaskDto?> =
        when (val r = signedIn { token -> get("v1/tasks/latest", token, chat) }.parse(TaskDto.serializer())) {
            is ApiResult.Ok -> ApiResult.Ok(r.value)
            is ApiResult.Failure -> if (r.status == NOT_FOUND) ApiResult.Ok(null) else r
            ApiResult.Offline -> ApiResult.Offline
            ApiResult.SignedOut -> ApiResult.SignedOut
        }

    override suspend fun decide(
        approvalId: String,
        deviceId: String,
        signatureBase64: String,
    ): ApiResult<Unit> =
        signedIn { token ->
            post(
                "v1/approvals/$approvalId/decide",
                json.encode(DecideBody.serializer(), DecideBody("approve", deviceId, signatureBase64)),
                token,
            )
        }.discard()

    override suspend fun cancelTask(taskId: String): ApiResult<Unit> =
        signedIn { token -> post("v1/tasks/$taskId/cancel", EMPTY_BODY, token) }.discard()

    override suspend fun taskSteps(taskId: String): ApiResult<List<StepDto>> =
        signedIn { token -> authorized(urlOf("v1", "tasks", taskId, "steps"), token).get().build() }
            .parse(StepsDto.serializer())
            .map { it.steps }

    override suspend fun reviewSession(taskId: String): ApiResult<ReviewSessionDto> =
        signedIn { token -> post("v1/tasks/$taskId/review-session", EMPTY_BODY, token) }
            .parse(ReviewSessionDto.serializer())

    override suspend fun takeoverSession(taskId: String): ApiResult<TakeoverSessionDto> =
        signedIn { token -> post("v1/tasks/$taskId/takeover-session", EMPTY_BODY, token) }
            .parse(TakeoverSessionDto.serializer())

    override suspend fun takeoverResult(
        taskId: String,
        body: TakeoverResultBody,
        key: String,
    ): ApiResult<Unit> =
        signedIn { token ->
            post(
                "v1/tasks/$taskId/takeover-result",
                json.encode(TakeoverResultBody.serializer(), body),
                token,
                key,
            )
        }.discard()

    override suspend fun reviewed(
        taskId: String,
        outcome: String,
        reference: String?,
    ): ApiResult<Unit> =
        signedIn { token ->
            post(
                "v1/tasks/$taskId/reviewed",
                json.encode(ReviewedBody.serializer(), ReviewedBody(outcome, reference)),
                token,
            )
        }.discard()

    override suspend fun submitSecret(
        taskId: String,
        code: String?,
        username: String?,
        password: String?,
    ): ApiResult<Unit> =
        signedIn { token ->
            post(
                "v1/tasks/$taskId/secret",
                json.encode(SecretBody.serializer(), SecretBody(code, username, password)),
                token,
            )
        }.discard()

    // --- connections (docs/app-api.md, "Connections: what Pambi may use") ---

    override suspend fun connections(): ApiResult<List<ConnectionDto>> =
        signedIn { token -> get("v1/me/connections", token) }
            .parse(ConnectionsDto.serializer())
            .map { it.connections }

    override suspend fun setConnectionEnabled(
        site: String,
        enabled: Boolean,
    ): ApiResult<ConnectionDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "connections", site), token)
                .put(json.encode(EnabledBody.serializer(), EnabledBody(enabled)))
                .build()
        }.parse(ConnectionDto.serializer())

    override suspend fun startConnect(
        site: String,
        idempotencyKey: String,
    ): ApiResult<ConnectStartDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "connections", site, "connect"), token)
                .header("Idempotency-Key", idempotencyKey)
                .post(EMPTY_BODY)
                .build()
        }.parse(ConnectStartDto.serializer())

    override suspend fun updateConnection(
        site: String,
        changes: ConnectionChangesBody,
    ): ApiResult<ConnectionDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "connections", site), token)
                .put(json.encode(ConnectionChangesBody.serializer(), changes))
                .build()
        }.parse(ConnectionDto.serializer())

    override suspend fun forgetLogin(site: String): ApiResult<Unit> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "connections", site, "login"), token).delete().build()
        }.discard()

    override suspend fun saveLogin(
        site: String,
        username: String,
        password: String,
    ): ApiResult<Unit> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "logins", site), token)
                .put(json.encode(LoginBody.serializer(), LoginBody(username, password)))
                .build()
        }.discard()

    override suspend fun secrets(): ApiResult<List<SavedSecretDto>> =
        signedIn { token -> get("v1/me/secrets", token) }.parse(SecretsDto.serializer()).map { it.secrets }

    override suspend fun addSecret(
        idempotencyKey: String,
        name: String,
        username: String,
        password: String,
    ): ApiResult<SavedSecretDto> =
        signedIn { token ->
            post(
                "v1/me/secrets",
                json.encode(
                    NewSecretBody.serializer(),
                    NewSecretBody(name, username.ifEmpty { null }, password),
                ),
                token,
                idempotencyKey,
            )
        }.parse(SavedSecretDto.serializer())

    override suspend fun deleteSecret(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "me", "secrets", id), token).delete().build() }.discard()

    override suspend fun files(): ApiResult<List<SavedFileDto>> =
        signedIn { token -> get("v1/me/files", token) }.parse(FilesDto.serializer()).map { it.files }

    override suspend fun uploadFile(
        idempotencyKey: String,
        name: String,
        label: String,
        mimeType: String,
        bytes: ByteArray,
    ): ApiResult<SavedFileDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "files"), token)
                .header("Idempotency-Key", idempotencyKey)
                .header("X-Pambi-File-Name", percentEncode(name))
                .header("X-Pambi-File-Label", percentEncode(label))
                .post(bytes.toRequestBody(mimeType.toMediaType()))
                .build()
        }.parse(SavedFileDto.serializer())

    override suspend fun deleteFile(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "me", "files", id), token).delete().build() }.discard()

    // --- bills found in mail or shared files ---

    override suspend fun bills(status: String): ApiResult<List<BillDto>> =
        signedIn { token ->
            val url =
                urlOf("v1", "me", "bills")
                    .newBuilder()
                    .addQueryParameter("status", status)
                    .build()
            authorized(url, token).get().build()
        }.parse(BillsDto.serializer()).map { it.bills }

    override suspend fun setBillStatus(
        idempotencyKey: String,
        id: String,
        status: String,
    ): ApiResult<BillDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "bills", id), token)
                .header("Idempotency-Key", idempotencyKey)
                .put(json.encode(BillStatusBody.serializer(), BillStatusBody(status)))
                .build()
        }.parse(BillDto.serializer())

    // --- routines (docs/app-api.md, "Routines: repeated tasks, on a schedule or with one tap") ---

    override suspend fun routines(): ApiResult<List<RoutineDto>> =
        signedIn { token -> get("v1/me/routines", token) }.parse(RoutinesDto.serializer()).map { it.routines }

    override suspend fun createRoutine(
        idempotencyKey: String,
        body: NewRoutineBody,
    ): ApiResult<RoutineDto> =
        signedIn { token ->
            post("v1/me/routines", json.encode(NewRoutineBody.serializer(), body), token, idempotencyKey)
        }.parse(RoutineDto.serializer())

    override suspend fun updateRoutine(
        id: String,
        body: RoutineChangesBody,
    ): ApiResult<RoutineDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "routines", id), token)
                .put(json.encode(RoutineChangesBody.serializer(), body))
                .build()
        }.parse(RoutineDto.serializer())

    override suspend fun deleteRoutine(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "me", "routines", id), token).delete().build() }.discard()

    override suspend fun runRoutine(
        idempotencyKey: String,
        id: String,
    ): ApiResult<RoutineRunDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "routines", id, "run"), token)
                .header("Idempotency-Key", idempotencyKey)
                .post(EMPTY_BODY)
                .build()
        }.parse(RoutineRunDto.serializer())

    override suspend fun routineSuggestions(): ApiResult<List<RoutineSuggestionDto>> =
        signedIn { token -> get("v1/me/routines/suggestions", token) }
            .parse(RoutineSuggestionsDto.serializer())
            .map { it.suggestions }

    // --- screen help (docs/app-api.md, "Screen help (Pambi Bubble)") ---

    override suspend fun askScreen(
        idempotencyKey: String,
        meta: ScreenMetaBody,
        image: ByteArray,
        imageMime: String,
        audio: ByteArray?,
        audioMime: String?,
        ocrJson: String?,
    ): ApiResult<ScreenAnswerDto> =
        signedIn { token ->
            // The picture and the recording live only in this request body: nothing is written to disk.
            val body =
                MultipartBody
                    .Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("meta", null, json.encode(ScreenMetaBody.serializer(), meta))
                    .addFormDataPart("image", "screen", image.toRequestBody(imageMime.toMediaType()))
                    .apply {
                        if (audio != null && audioMime != null) {
                            addFormDataPart("audio", "question", audio.toRequestBody(audioMime.toMediaType()))
                        }
                        if (ocrJson != null) {
                            addFormDataPart("ocr", "ocr", ocrJson.toRequestBody("application/json".toMediaType()))
                        }
                    }.build()
            authorized(urlOf("v1", "screen", "ask"), token)
                .header("Idempotency-Key", idempotencyKey)
                .post(body)
                .build()
        }.parse(ScreenAnswerDto.serializer())

    override suspend fun warmScreen(): ApiResult<Unit> =
        signedIn { token -> post("v1/screen/warm", EMPTY_BODY, token) }.discard()

    override suspend fun endScreenSession(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "screen", "sessions", id), token).delete().build() }.discard()

    override suspend fun withdrawConsents(types: List<String>): ApiResult<Unit> =
        signedIn { token ->
            post("v1/me/consents/withdraw", json.encode(WithdrawBody.serializer(), WithdrawBody(types)), token)
        }.discard()

    override suspend fun checkScam(
        idempotencyKey: String,
        body: ScamCheckBody,
    ): ApiResult<ScamCheckDto> =
        signedIn { token ->
            post("v1/scam/check", json.encode(ScamCheckBody.serializer(), body), token, idempotencyKey)
        }.parse(ScamCheckDto.serializer())

    override suspend fun reportScam(
        idempotencyKey: String,
        checkId: String,
        body: ScamReportBody,
    ): ApiResult<ScamReportDto> =
        postJson(
            idempotencyKey,
            json.encode(ScamReportBody.serializer(), body),
            "scam",
            "check",
            checkId,
            "report",
        ).parse(ScamReportDto.serializer())

    override suspend fun scamCheck(checkId: String): ApiResult<ScamCheckDto> =
        signedIn { token ->
            authorized(urlOf("v1", "scam", "check", checkId), token).get().build()
        }.parse(ScamCheckDto.serializer())

    // --- health (docs/app-api.md, "Health: prescriptions, medicine reminders, emergency") ---

    override suspend fun health(): ApiResult<HealthDto> =
        signedIn { token -> get("v1/me/health", token) }.parse(HealthDto.serializer())

    override suspend fun giveHealthConsent(version: String): ApiResult<Unit> =
        recordConsents(listOf(HEALTH_CONSENT), version)

    override suspend fun withdrawHealthConsent(): ApiResult<Unit> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "consents", HEALTH_CONSENT), token).delete().build()
        }.discard()

    override suspend fun prescriptions(): ApiResult<List<PrescriptionSummaryDto>> =
        signedIn { token -> get("v1/me/prescriptions", token) }
            .parse(PrescriptionsDto.serializer())
            .map { it.prescriptions }

    override suspend fun addPrescription(
        idempotencyKey: String,
        fileId: String,
    ): ApiResult<NewPrescriptionDto> =
        signedIn { token ->
            post(
                "v1/me/prescriptions",
                json.encode(NewPrescriptionBody.serializer(), NewPrescriptionBody(fileId)),
                token,
                idempotencyKey,
            )
        }.parse(NewPrescriptionDto.serializer())

    override suspend fun prescription(id: String): ApiResult<PrescriptionDto> =
        signedIn { token -> authorized(urlOf("v1", "me", "prescriptions", id), token).get().build() }
            .parse(PrescriptionDto.serializer())

    override suspend fun savePrescription(
        id: String,
        body: PrescriptionLinesBody,
    ): ApiResult<PrescriptionDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "prescriptions", id), token)
                .put(json.encode(PrescriptionLinesBody.serializer(), body))
                .build()
        }.parse(PrescriptionDto.serializer())

    override suspend fun deletePrescription(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "me", "prescriptions", id), token).delete().build() }.discard()

    override suspend fun prescriptionSpeech(
        id: String,
        lang: String,
    ): ApiResult<SpeechDto> =
        signedIn { token ->
            val url =
                urlOf("v1", "me", "prescriptions", id, "speech").newBuilder().addQueryParameter("lang", lang).build()
            authorized(url, token).get().build()
        }.parse(SpeechDto.serializer())

    override suspend fun prescriptionSpeechAudio(
        id: String,
        n: Int,
        lang: String,
    ): ApiResult<SpokenAudio> =
        signedIn { token ->
            val url =
                urlOf("v1", "me", "prescriptions", id, "speech", n.toString(), "audio")
                    .newBuilder()
                    .addQueryParameter("lang", lang)
                    .build()
            authorized(url, token).get().build()
        }.audio()

    override suspend fun reminderProposals(id: String): ApiResult<TimesDto> =
        signedIn { token -> authorized(urlOf("v1", "me", "prescriptions", id, "times"), token).get().build() }
            .parse(TimesDto.serializer())

    override suspend fun medicines(): ApiResult<List<MedicineCourseDto>> =
        signedIn { token -> get("v1/me/medicines", token) }.parse(MedicineCoursesDto.serializer()).map { it.courses }

    override suspend fun addMedicine(
        idempotencyKey: String,
        body: NewMedicineBody,
    ): ApiResult<MedicineCourseDto> =
        signedIn { token ->
            post("v1/me/medicines", json.encode(NewMedicineBody.serializer(), body), token, idempotencyKey)
        }.parse(MedicineCourseDto.serializer())

    override suspend fun updateMedicine(
        id: String,
        body: MedicineChangesBody,
    ): ApiResult<MedicineCourseDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "medicines", id), token)
                .put(json.encode(MedicineChangesBody.serializer(), body))
                .build()
        }.parse(MedicineCourseDto.serializer())

    override suspend fun deleteMedicine(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "me", "medicines", id), token).delete().build() }.discard()

    // --- family (docs/family.md) ---

    override suspend fun createInvite(
        idempotencyKey: String,
        termsVersion: String,
    ): ApiResult<InviteDto> =
        postJson(idempotencyKey, json.encode(InviteBody.serializer(), InviteBody(termsVersion)), "family", "invites")
            .parse(InviteDto.serializer())

    override suspend fun rotateInvite(
        idempotencyKey: String,
        id: String,
    ): ApiResult<InviteDto> =
        postJson(idempotencyKey, EMPTY_BODY, "family", "invites", id, "rotate").parse(InviteDto.serializer())

    override suspend fun deleteInvite(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "family", "invites", id), token).delete().build() }.discard()

    override suspend fun redeemInvite(
        idempotencyKey: String,
        body: RedeemBody,
    ): ApiResult<RedeemDto> =
        postJson(idempotencyKey, json.encode(RedeemBody.serializer(), body), "family", "invites", "redeem")
            .parse(RedeemDto.serializer())

    override suspend fun acceptLink(
        idempotencyKey: String,
        id: String,
        body: SignedScopesBody,
    ): ApiResult<LinkDto> =
        postJson(idempotencyKey, json.encode(SignedScopesBody.serializer(), body), "family", "links", id, "accept")
            .parse(LinkDto.serializer())

    override suspend fun confirmLink(
        idempotencyKey: String,
        id: String,
        body: SignedScopesBody,
    ): ApiResult<LinkDto> =
        postJson(idempotencyKey, json.encode(SignedScopesBody.serializer(), body), "family", "links", id, "confirm")
            .parse(LinkDto.serializer())

    override suspend fun declineLink(
        idempotencyKey: String,
        id: String,
    ): ApiResult<LinkDto> =
        postJson(idempotencyKey, EMPTY_BODY, "family", "links", id, "decline").parse(LinkDto.serializer())

    override suspend fun keepLink(
        idempotencyKey: String,
        id: String,
    ): ApiResult<LinkDto> =
        postJson(idempotencyKey, EMPTY_BODY, "family", "links", id, "keep").parse(LinkDto.serializer())

    override suspend fun reconsent(
        idempotencyKey: String,
        id: String,
        keep: Boolean,
    ): ApiResult<LinkDto> =
        postJson(
            idempotencyKey,
            json.encode(ReconsentBody.serializer(), ReconsentBody(keep)),
            "family",
            "links",
            id,
            "reconsent",
        ).parse(LinkDto.serializer())

    override suspend fun links(): ApiResult<List<LinkDto>> =
        getJson("family", "links").parse(LinksDto.serializer()).map { it.links }

    override suspend fun link(id: String): ApiResult<LinkDto> =
        getJson("family", "links", id).parse(LinkDto.serializer())

    override suspend fun updateLink(
        id: String,
        body: LinkChangesBody,
    ): ApiResult<LinkDto> =
        signedIn { token ->
            authorized(urlOf("v1", "family", "links", id), token)
                .put(json.encode(LinkChangesBody.serializer(), body))
                .build()
        }.parse(LinkDto.serializer())

    override suspend fun endLink(
        id: String,
        tellHelper: Boolean,
    ): ApiResult<Unit> =
        signedIn { token ->
            authorized(urlOf("v1", "family", "links", id), token)
                .apply {
                    if (tellHelper) delete(json.encode(EndLinkBody.serializer(), EndLinkBody(true))) else delete()
                }.build()
        }.discard()

    override suspend fun requestScope(
        idempotencyKey: String,
        id: String,
        scope: String,
    ): ApiResult<Unit> =
        postJson(
            idempotencyKey,
            json.encode(ScopeRequestBody.serializer(), ScopeRequestBody(scope)),
            "family",
            "links",
            id,
            "request-scope",
        ).discard()

    override suspend fun accessLog(limit: Int): ApiResult<List<AccessEntryDto>> =
        getJson("me", "family", "access-log", query = mapOf("limit" to limit.toString()))
            .parse(AccessLogDto.serializer())
            .map { it.entries }

    override suspend fun createProposal(
        idempotencyKey: String,
        linkId: String,
        body: ProposalBody,
    ): ApiResult<ProposalDto> =
        postJson(idempotencyKey, json.encode(ProposalBody.serializer(), body), "family", "links", linkId, "proposals")
            .parse(ProposalDto.serializer())

    override suspend fun linkProposals(linkId: String): ApiResult<List<ProposalDto>> =
        getJson("family", "links", linkId, "proposals").parse(ProposalsDto.serializer()).map { it.proposals }

    override suspend fun withdrawProposal(id: String): ApiResult<Unit> =
        signedIn { token -> authorized(urlOf("v1", "family", "proposals", id), token).delete().build() }.discard()

    override suspend fun ownerProposals(): ApiResult<List<ProposalDto>> =
        getJson("family", "proposals").parse(ProposalsDto.serializer()).map { it.proposals }

    override suspend fun acceptProposal(
        idempotencyKey: String,
        id: String,
    ): ApiResult<AcceptedProposalDto> =
        postJson(
            idempotencyKey,
            EMPTY_BODY,
            "family",
            "proposals",
            id,
            "accept",
        ).parse(AcceptedProposalDto.serializer())

    override suspend fun declineProposal(
        idempotencyKey: String,
        id: String,
    ): ApiResult<Unit> = postJson(idempotencyKey, EMPTY_BODY, "family", "proposals", id, "decline").discard()

    override suspend fun helperRoutines(linkId: String): ApiResult<List<RoutineDto>> =
        getJson("family", "links", linkId, "routines").parse(RoutinesDto.serializer()).map { it.routines }

    override suspend fun setHelperRoutineEnabled(
        linkId: String,
        routineId: String,
        enabled: Boolean,
    ): ApiResult<RoutineDto> =
        signedIn { token ->
            authorized(urlOf("v1", "family", "links", linkId, "routines", routineId), token)
                .put(json.encode(EnabledOnlyBody.serializer(), EnabledOnlyBody(enabled)))
                .build()
        }.parse(RoutineDto.serializer())

    override suspend fun digestToday(linkId: String): ApiResult<DigestDto> =
        getJson("family", "links", linkId, "digests", "today").parse(DigestDto.serializer())

    override suspend fun digests(
        linkId: String,
        limit: Int,
    ): ApiResult<List<DigestDto>> =
        getJson("family", "links", linkId, "digests", query = mapOf("limit" to limit.toString()))
            .parse(DigestsDto.serializer())
            .map { it.digests }

    override suspend fun alerts(
        linkId: String?,
        limit: Int,
    ): ApiResult<List<AlertDto>> {
        val query =
            buildMap {
                if (linkId != null) put("link_id", linkId)
                put("limit", limit.toString())
            }
        return getJson("family", "alerts", query = query).parse(AlertsDto.serializer()).map { it.alerts }
    }

    override suspend fun markAlertSeen(
        idempotencyKey: String,
        id: String,
    ): ApiResult<Unit> = postJson(idempotencyKey, EMPTY_BODY, "family", "alerts", id, "seen").discard()

    override suspend fun helperTask(
        linkId: String,
        taskId: String,
    ): ApiResult<HelperTaskDto> = getJson("family", "links", linkId, "tasks", taskId).parse(HelperTaskDto.serializer())

    override suspend fun askHelp(
        idempotencyKey: String,
        body: AskHelpBody,
    ): ApiResult<HelpSentDto> =
        postJson(
            idempotencyKey,
            json.encode(AskHelpBody.serializer(), body),
            "me",
            "help",
        ).parse(HelpSentDto.serializer())

    override suspend fun myHelp(): ApiResult<List<HelpDto>> =
        getJson("me", "help").parse(HelpListDto.serializer()).map { it.help }

    override suspend fun closeHelp(
        idempotencyKey: String,
        id: String,
    ): ApiResult<Unit> = postJson(idempotencyKey, EMPTY_BODY, "me", "help", id, "close").discard()

    override suspend fun helperHelp(includeClosed: Boolean): ApiResult<List<HelpDto>> =
        getJson("family", "help", query = mapOf("state" to if (includeClosed) "all" else "open"))
            .parse(HelpListDto.serializer())
            .map { it.help }

    override suspend fun replyHelp(
        idempotencyKey: String,
        id: String,
        text: String,
    ): ApiResult<HelpReplySentDto> =
        postJson(
            idempotencyKey,
            json.encode(HelpReplyBody.serializer(), HelpReplyBody(text)),
            "family",
            "help",
            id,
            "reply",
        ).parse(HelpReplySentDto.serializer())

    override suspend fun replyHelpVoice(
        idempotencyKey: String,
        id: String,
        audio: ByteArray,
        mimeType: String,
    ): ApiResult<HelpReplySentDto> =
        postJson(idempotencyKey, audio.toRequestBody(mimeType.toMediaType()), "family", "help", id, "reply-voice")
            .parse(HelpReplySentDto.serializer())

    override suspend fun sos(idempotencyKey: String): ApiResult<SosDto> =
        postJson(idempotencyKey, EMPTY_BODY, "me", "sos").parse(SosDto.serializer())

    override suspend fun meUi(): ApiResult<MeUiDto> = getJson("me").parse(MeUiDto.serializer())

    override suspend fun setMeUi(body: MeUiBody): ApiResult<MeUiDto> =
        signedIn { token ->
            authorized(urlOf("v1", "me", "ui"), token).put(json.encode(MeUiBody.serializer(), body)).build()
        }.parse(MeUiDto.serializer())

    /** A signed-in POST under /v1 with its Idempotency-Key. Each path segment is encoded on its own. */
    private suspend fun postJson(
        idempotencyKey: String,
        body: RequestBody,
        vararg segments: String,
    ): ApiResult<Response> =
        signedIn { token ->
            authorized(urlOf("v1", *segments), token)
                .header("Idempotency-Key", idempotencyKey)
                .post(body)
                .build()
        }

    private suspend fun getJson(
        vararg segments: String,
        query: Map<String, String> = emptyMap(),
    ): ApiResult<Response> =
        signedIn { token ->
            val url =
                urlOf("v1", *segments)
                    .newBuilder()
                    .apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }
                    .build()
            authorized(url, token).get().build()
        }

    override fun stream(lastEventId: String?): Flow<SseEvent> =
        flow {
            val job = currentCoroutineContext().job
            var live: Call? = null
            val opened =
                signedIn(streamClient, onCall = { live = it }) { token ->
                    Request
                        .Builder()
                        .url(url("v1/stream"))
                        .header("Authorization", "Bearer $token")
                        .header("Accept", "text/event-stream")
                        .apply { if (lastEventId != null) header("Last-Event-ID", lastEventId) }
                        .build()
                }
            val response =
                when (opened) {
                    is ApiResult.Ok -> opened.value
                    is ApiResult.Failure -> throw StreamException(opened)
                    ApiResult.Offline -> throw StreamException(ApiResult.Offline)
                    ApiResult.SignedOut -> throw StreamException(ApiResult.SignedOut)
                }
            // Cancelling the collector cancels the blocked read.
            val cancelOnDone = job.invokeOnCompletion { live?.cancel() }
            try {
                response.use { r ->
                    emit(SseEvent(id = null, type = SseEvent.OPEN, data = ""))
                    val body = r.body
                    try {
                        for (event in body.source().sseEvents()) emit(event)
                    } catch (e: IOException) {
                        if (!job.isActive) throw CancellationException("stream cancelled", e)
                        throw StreamException(ApiResult.Offline)
                    }
                }
            } finally {
                cancelOnDone.dispose()
            }
        }.flowOn(Dispatchers.IO)

    // --- requests ---

    private fun url(path: String): HttpUrl = baseUrl.newBuilder().addPathSegments(path).build()

    /** Each segment is encoded on its own, so a site or id can never add a path of its own. */
    private fun urlOf(vararg segments: String): HttpUrl =
        baseUrl.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()

    private fun authorized(
        url: HttpUrl,
        token: String,
    ): Request.Builder = Request.Builder().url(url).header("Authorization", "Bearer $token")

    private fun get(
        path: String,
        token: String,
        chat: String = DEFAULT_CHAT_ID,
    ): Request =
        Request
            .Builder()
            .url(url(path))
            .header("Authorization", "Bearer $token")
            .apply { if (chat != DEFAULT_CHAT_ID) header("X-Pambi-Chat", chat) }
            .get()
            .build()

    private fun post(
        path: String,
        body: RequestBody,
        token: String? = null,
        idempotencyKey: String? = null,
        location: DeviceLocation? = null,
        chat: String = DEFAULT_CHAT_ID,
    ): Request =
        Request
            .Builder()
            .url(url(path))
            .apply {
                if (token != null) header("Authorization", "Bearer $token")
                if (idempotencyKey != null) header("Idempotency-Key", idempotencyKey)
                if (location != null) header("X-Pambi-Location", location.asHeader())
                if (chat != DEFAULT_CHAT_ID) header("X-Pambi-Chat", chat)
            }.post(body)
            .build()

    /** "lat,lon,accuracy": rounded to about a metre, with a dot as the decimal mark whatever the phone's language. */
    private fun DeviceLocation.asHeader(): String =
        String.format(Locale.ROOT, "%.5f,%.5f,%.0f", latitude, longitude, accuracyMeters)

    private fun <T> Json.encode(
        serializer: KSerializer<T>,
        value: T,
    ): RequestBody = encodeToString(serializer, value).toRequestBody(JSON)

    // --- sending ---

    /** Runs the request. A non-2xx answer becomes a [ApiResult.Failure] (its body read and closed). */
    private suspend fun open(
        request: Request,
        http: OkHttpClient = client,
        onCall: ((Call) -> Unit)? = null,
    ): ApiResult<Response> {
        val call = http.newCall(request)
        onCall?.invoke(call)
        val response =
            try {
                call.await()
            } catch (_: IOException) {
                return ApiResult.Offline
            }
        if (response.isSuccessful) return ApiResult.Ok(response)
        val code =
            response.use { r ->
                runCatching { json.decodeFromString(ProblemDto.serializer(), r.body.string()) }
                    .getOrNull()
                    // Some routes still answer {"detail": "<code>"}: take the detail only when it is a bare code,
                    // never a sentence (which could carry user data).
                    ?.let { it.code ?: it.detail?.takeIf { d -> PROBLEM_CODE.matches(d) } }
            }
        val retryAfter =
            response
                .header("Retry-After")
                ?.trim()
                ?.toLongOrNull()
                ?.takeIf { it >= 0 }
        return ApiResult.Failure(response.code, code, retryAfter)
    }

    /** A signed-in call: adds the token, and on a 401 refreshes the session once and repeats the call. */
    private suspend fun signedIn(
        http: OkHttpClient = client,
        onCall: ((Call) -> Unit)? = null,
        build: (token: String) -> Request,
    ): ApiResult<Response> {
        val first = sessions.read() ?: return endSession()
        val result = open(build(first.access), http, onCall)
        if (result !is ApiResult.Failure || result.status != UNAUTHORIZED) return result
        return when (refresh(staleAccess = first.access)) {
            Refresh.Done -> {
                val renewed = sessions.read() ?: return endSession()
                open(build(renewed.access), http, onCall)
            }

            Refresh.Offline -> {
                ApiResult.Offline
            }

            Refresh.Over -> {
                ApiResult.SignedOut
            }
        }
    }

    /** No usable session is stored: tell the app, so it sends the user to sign in rather than wait. */
    private suspend fun endSession(): ApiResult.SignedOut {
        onSignedOut()
        return ApiResult.SignedOut
    }

    private enum class Refresh { Done, Offline, Over }

    private suspend fun refresh(staleAccess: String): Refresh =
        refreshLock.withLock {
            val current = sessions.read() ?: return Refresh.Over
            // Someone else refreshed while this call waited: use theirs, never spend the refresh token twice.
            if (current.access != staleAccess) return Refresh.Done
            val answer =
                open(post("v1/auth/refresh", json.encode(RefreshBody.serializer(), RefreshBody(current.refresh))))
                    .parse(TokensDto.serializer())
            when (answer) {
                is ApiResult.Ok -> {
                    // Saved before anything uses it: losing the new refresh token would end the session.
                    sessions.write(
                        StoredSession(
                            access = answer.value.accessToken,
                            refresh = answer.value.refreshToken,
                            deviceId = current.deviceId,
                            devicePublicKey = current.devicePublicKey,
                        ),
                    )
                    Refresh.Done
                }

                is ApiResult.Failure -> {
                    if (answer.status == UNAUTHORIZED) {
                        sessions.clear()
                        onSignedOut()
                        Refresh.Over
                    } else {
                        Refresh.Offline
                    }
                }

                ApiResult.Offline, ApiResult.SignedOut -> {
                    Refresh.Offline
                }
            }
        }

    private fun <T> ApiResult<Response>.parse(serializer: KSerializer<T>): ApiResult<T> =
        when (this) {
            is ApiResult.Ok -> {
                value.use { r ->
                    try {
                        ApiResult.Ok(json.decodeFromString(serializer, r.body.string()))
                    } catch (_: IOException) {
                        ApiResult.Offline
                    } catch (_: kotlinx.serialization.SerializationException) {
                        ApiResult.Failure(r.code, "bad_response")
                    }
                }
            }

            is ApiResult.Failure -> {
                this
            }

            ApiResult.Offline -> {
                ApiResult.Offline
            }

            ApiResult.SignedOut -> {
                ApiResult.SignedOut
            }
        }

    /** The body as audio, with its type ("audio/wav" when the server does not say). */
    private fun ApiResult<Response>.audio(): ApiResult<SpokenAudio> =
        when (this) {
            is ApiResult.Ok -> {
                value.use { response ->
                    try {
                        val type =
                            response
                                .header("Content-Type")
                                ?.substringBefore(";")
                                ?.trim()
                                .orEmpty()
                        ApiResult.Ok(SpokenAudio(response.body.bytes(), type.ifEmpty { "audio/wav" }))
                    } catch (_: IOException) {
                        ApiResult.Offline
                    }
                }
            }

            is ApiResult.Failure -> {
                this
            }

            ApiResult.Offline -> {
                ApiResult.Offline
            }

            ApiResult.SignedOut -> {
                ApiResult.SignedOut
            }
        }

    private fun ApiResult<Response>.discard(): ApiResult<Unit> =
        when (this) {
            is ApiResult.Ok -> {
                value.close()
                ApiResult.Ok(Unit)
            }

            is ApiResult.Failure -> {
                this
            }

            ApiResult.Offline -> {
                ApiResult.Offline
            }

            ApiResult.SignedOut -> {
                ApiResult.SignedOut
            }
        }

    private fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> =
        when (this) {
            is ApiResult.Ok -> ApiResult.Ok(transform(value))
            is ApiResult.Failure -> this
            ApiResult.Offline -> ApiResult.Offline
            ApiResult.SignedOut -> ApiResult.SignedOut
        }

    private companion object {
        val JSON = "application/json".toMediaType()
        val EMPTY_BODY = "{}".toRequestBody(JSON)
        const val UNAUTHORIZED = 401
        const val NOT_FOUND = 404
        const val HEALTH_CONSENT = "health_features"

        val PROBLEM_CODE = Regex("^[a-z][a-z0-9_]{1,48}$")
    }
}

/** Percent-encodes UTF-8 text for a header (RFC 3986: a space is %20, never "+"). */
internal fun percentEncode(text: String): String = URLEncoder.encode(text, Charsets.UTF_8.name()).replace("+", "%20")

private suspend fun Call.await(): Response =
    suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(
                    call: Call,
                    e: IOException,
                ) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(
                    call: Call,
                    response: Response,
                ) {
                    if (cont.isActive) cont.resume(response) else response.close()
                }
            },
        )
    }
