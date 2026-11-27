package com.pambilabs.feature.family

import com.pambilabs.core.data.family.AcceptedProposal
import com.pambilabs.core.data.family.AccessEntry
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyConsent
import com.pambilabs.core.data.family.FamilyDigest
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyInvite
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyProposal
import com.pambilabs.core.data.family.FamilyQr
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.HelpRequest
import com.pambilabs.core.data.family.HelperTask
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.OtherPerson
import com.pambilabs.core.data.family.ProposalKind
import com.pambilabs.core.data.family.ProposalState
import com.pambilabs.core.data.family.RedeemedInvite
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.voice.LocalSpeaker
import com.pambilabs.core.data.voice.Recording
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalTime
import java.util.Locale

val NOW: Instant = Instant.parse("2026-11-28T10:00:00Z")

fun link(
    id: String = "fam-1",
    role: LinkRole = LinkRole.Owner,
    state: LinkState = LinkState.Active,
    name: String = "Riya",
    scopes: Set<String> = FamilyScopes.DEFAULTS + FamilyScopes.SOS,
    method: String = "qr",
    undoUntil: Instant? = null,
    coolingUntil: Instant? = null,
    scopeRequests: Set<String> = emptySet(),
) = FamilyLink(
    id = id,
    role = role,
    state = state,
    method = method,
    other = OtherPerson(name, "4821", null),
    label = name,
    scopes = scopes,
    digestTime = null,
    acceptedAt = NOW.minusSeconds(3600),
    coolingUntil = coolingUntil,
    undoUntil = undoUntil,
    reconsentDue = null,
    endedAt = null,
    scopeRequests = scopeRequests,
)

fun proposal(
    id: String = "fpr-1",
    state: ProposalState = ProposalState.Pending,
) = FamilyProposal(
    id = id,
    linkId = "fam-1",
    from = "Riya",
    kind = ProposalKind.Routine,
    title = "Jio recharge",
    prompt = "Recharge Papa's Jio ₹299",
    schedule = RoutineSchedule.Monthly(1, LocalTime.of(10, 0)),
    state = state,
    createdAt = NOW,
    expiresAt = null,
)

/** A scripted family backend: every call is recorded, each answer can be set per test. */
class FakeFamily : FamilyRepository {
    val calls = mutableListOf<String>()
    var links: FamilyResult<List<FamilyLink>> = FamilyResult.Success(emptyList())
    var redeem: FamilyResult<RedeemedInvite> =
        FamilyResult.Success(
            RedeemedInvite(
                link(state = LinkState.Pending),
                FamilyConsent(
                    "fo-1",
                    FamilyScopes.DEFAULTS + FamilyScopes.SHARE_ADDRESSES,
                    FamilyScopes.ORDER,
                    setOf("sos"),
                ),
            ),
        )
    var linkResult: FamilyResult<FamilyLink> = FamilyResult.Success(link())
    var unit: FamilyResult<Unit> = FamilyResult.Success(Unit)
    var help: FamilyResult<Int> = FamilyResult.Success(1)
    var sos: FamilyResult<Int> = FamilyResult.Success(2)
    var proposals: FamilyResult<List<FamilyProposal>> = FamilyResult.Success(emptyList())
    var digest: FamilyResult<FamilyDigest> = FamilyResult.Success(FamilyDigest(null, "fam-1", null, emptyList()))
    var alerts: FamilyResult<List<FamilyAlert>> = FamilyResult.Success(emptyList())
    var helpRequests: FamilyResult<List<HelpRequest>> = FamilyResult.Success(emptyList())
    var routines: FamilyResult<List<Routine>> = FamilyResult.Success(emptyList())
    var voiceWords: FamilyResult<String> = FamilyResult.Success("Yes Papa, pay it")
    var invite: FamilyResult<FamilyInvite> =
        FamilyResult.Success(
            FamilyInvite("fin-1", "48213907", "pambi-family-v1:fin-1:abcdefghijklmnop1234", null, null),
        )

    /** The last accept, confirm or widen: (link, scopes, version, signature). */
    var signedCall: List<Any?>? = null
    var lastSuggest: List<Any?>? = null
    var lastHelp: List<Any?>? = null

    override suspend fun createInvite() = invite.also { calls += "createInvite" }

    override suspend fun rotateInvite(id: String) = invite.also { calls += "rotate:$id" }

    override suspend fun deleteInvite(id: String) = unit.also { calls += "deleteInvite:$id" }

    override suspend fun redeemQr(qr: FamilyQr) = redeem.also { calls += "redeemQr:${qr.raw}" }

    override suspend fun redeemCode(code: String) = redeem.also { calls += "redeemCode:$code" }

    override suspend fun accept(
        linkId: String,
        scopes: Set<String>,
        label: String?,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink> {
        calls += "accept:$linkId"
        signedCall = listOf(linkId, scopes, consentVersion, signatureBase64)
        return linkResult
    }

    override suspend fun confirm(
        linkId: String,
        scopes: Set<String>,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink> {
        calls += "confirm:$linkId"
        signedCall = listOf(linkId, scopes, consentVersion, signatureBase64)
        return linkResult
    }

    override suspend fun decline(linkId: String) = linkResult.also { calls += "decline:$linkId" }

    override suspend fun keep(linkId: String) = linkResult.also { calls += "keep:$linkId" }

    override suspend fun reconsent(
        linkId: String,
        keep: Boolean,
    ) = linkResult.also { calls += "reconsent:$linkId:$keep" }

    override suspend fun links() = links.also { calls += "links" }

    override suspend fun link(id: String) = linkResult.also { calls += "link:$id" }

    override suspend fun narrowScopes(
        linkId: String,
        scopes: Set<String>,
    ) = linkResult.also { calls += "narrow:$linkId:${scopes.sorted()}" }

    override suspend fun widenScopes(
        linkId: String,
        scopes: Set<String>,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink> {
        calls += "widen:$linkId:${scopes.sorted()}"
        signedCall = listOf(linkId, scopes, consentVersion, signatureBase64)
        return linkResult
    }

    override suspend fun setLabel(
        linkId: String,
        label: String,
    ) = linkResult.also { calls += "label:$label" }

    override suspend fun setDigestTime(
        linkId: String,
        time: LocalTime,
    ) = linkResult.also { calls += "digestTime:$time" }

    override suspend fun end(
        linkId: String,
        tellHelper: Boolean,
    ) = unit.also { calls += "end:$linkId:$tellHelper" }

    override suspend fun requestScope(
        linkId: String,
        scope: String,
    ) = unit.also { calls += "requestScope:$scope" }

    override suspend fun accessLog(): FamilyResult<List<AccessEntry>> = FamilyResult.Success(emptyList())

    override suspend fun suggest(
        linkId: String,
        title: String,
        prompt: String,
        schedule: RoutineSchedule?,
    ): FamilyResult<FamilyProposal> {
        lastSuggest = listOf(linkId, title, prompt, schedule)
        return FamilyResult.Success(proposal())
    }

    override suspend fun proposalsOn(linkId: String) = proposals.also { calls += "proposalsOn" }

    override suspend fun withdraw(proposalId: String) = unit.also { calls += "withdraw:$proposalId" }

    override suspend fun pendingProposals() = proposals.also { calls += "pendingProposals" }

    override suspend fun acceptProposal(id: String): FamilyResult<AcceptedProposal> {
        calls += "acceptProposal:$id"
        return FamilyResult.Success(AcceptedProposal.RoutineMade(null))
    }

    override suspend fun declineProposal(id: String) = unit.also { calls += "declineProposal:$id" }

    override suspend fun suggestedRoutines(linkId: String) = routines.also { calls += "routines" }

    override suspend fun setSuggestedRoutineEnabled(
        linkId: String,
        routineId: String,
        enabled: Boolean,
    ): FamilyResult<Routine> {
        calls += "routineEnabled:$routineId:$enabled"
        val r = (routines as FamilyResult.Success).value.first { it.id == routineId }
        return FamilyResult.Success(r.copy(enabled = enabled))
    }

    override suspend fun digestToday(linkId: String) = digest.also { calls += "digest" }

    override suspend fun alerts(linkId: String?) = alerts.also { calls += "alerts" }

    override suspend fun markSeen(alertId: String) = unit.also { calls += "seen:$alertId" }

    override suspend fun helperTask(
        linkId: String,
        taskId: String,
    ): FamilyResult<HelperTask> = FamilyResult.Failure(FamilyError.NotFound)

    override suspend fun askForHelp(
        text: String?,
        taskId: String?,
        linkId: String?,
    ): FamilyResult<Int> {
        lastHelp = listOf(text, taskId, linkId)
        return help
    }

    override suspend fun myHelpRequests(): FamilyResult<List<HelpRequest>> = FamilyResult.Success(emptyList())

    override suspend fun closeHelp(id: String) = unit

    override suspend fun helpForMe(includeClosed: Boolean) = helpRequests.also { calls += "helpForMe" }

    override suspend fun reply(
        helpId: String,
        text: String,
    ) = unit.also { calls += "reply:$helpId:$text" }

    override suspend fun replyByVoice(
        helpId: String,
        recording: Recording,
    ) = voiceWords.also { calls += "replyVoice:$helpId:${recording.bytes.size}" }

    override suspend fun sos() = sos.also { calls += "sos" }
}

class FakeSpeaker : LocalSpeaker {
    val said = mutableListOf<String>()
    private val now = MutableStateFlow(false)
    override val speaking: StateFlow<Boolean> = now

    override fun speak(
        text: String,
        locale: Locale,
    ) {
        said += text
    }

    override fun stop() = Unit
}
