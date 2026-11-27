package com.pambilabs.core.data.family

import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.voice.Recording

/**
 * Family mode over the backend. Every mutating call carries a fresh Idempotency-Key. Calls that widen what a helper
 * sees take a signature the caller made with the device key after biometrics ([FamilySigning.message]); this class
 * never signs anything itself.
 */
@Suppress("TooManyFunctions")
interface FamilyRepository {
    // --- helper ---
    suspend fun createInvite(): FamilyResult<FamilyInvite>

    suspend fun rotateInvite(id: String): FamilyResult<FamilyInvite>

    suspend fun deleteInvite(id: String): FamilyResult<Unit>

    // --- owner: linking ---
    suspend fun redeemQr(qr: FamilyQr): FamilyResult<RedeemedInvite>

    suspend fun redeemCode(code: String): FamilyResult<RedeemedInvite>

    suspend fun accept(
        linkId: String,
        scopes: Set<String>,
        label: String?,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink>

    suspend fun confirm(
        linkId: String,
        scopes: Set<String>,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink>

    suspend fun decline(linkId: String): FamilyResult<FamilyLink>

    suspend fun keep(linkId: String): FamilyResult<FamilyLink>

    suspend fun reconsent(
        linkId: String,
        keep: Boolean,
    ): FamilyResult<FamilyLink>

    // --- both ---
    suspend fun links(): FamilyResult<List<FamilyLink>>

    suspend fun link(id: String): FamilyResult<FamilyLink>

    /** Owner: narrowing needs no signature. */
    suspend fun narrowScopes(
        linkId: String,
        scopes: Set<String>,
    ): FamilyResult<FamilyLink>

    /** Owner: widening is signed with verb "scopes" over the whole new list. */
    suspend fun widenScopes(
        linkId: String,
        scopes: Set<String>,
        consentVersion: String,
        signatureBase64: String,
    ): FamilyResult<FamilyLink>

    suspend fun setLabel(
        linkId: String,
        label: String,
    ): FamilyResult<FamilyLink>

    /** Helper only. */
    suspend fun setDigestTime(
        linkId: String,
        time: java.time.LocalTime,
    ): FamilyResult<FamilyLink>

    /** Ends the link. [tellHelper] matters only for the owner; quiet by default. */
    suspend fun end(
        linkId: String,
        tellHelper: Boolean = false,
    ): FamilyResult<Unit>

    suspend fun requestScope(
        linkId: String,
        scope: String,
    ): FamilyResult<Unit>

    suspend fun accessLog(): FamilyResult<List<AccessEntry>>

    // --- suggestions ---
    suspend fun suggest(
        linkId: String,
        title: String,
        prompt: String,
        schedule: RoutineSchedule?,
    ): FamilyResult<FamilyProposal>

    suspend fun proposalsOn(linkId: String): FamilyResult<List<FamilyProposal>>

    suspend fun withdraw(proposalId: String): FamilyResult<Unit>

    /** Owner: pending suggestions only. */
    suspend fun pendingProposals(): FamilyResult<List<FamilyProposal>>

    suspend fun acceptProposal(id: String): FamilyResult<AcceptedProposal>

    suspend fun declineProposal(id: String): FamilyResult<Unit>

    suspend fun suggestedRoutines(linkId: String): FamilyResult<List<Routine>>

    suspend fun setSuggestedRoutineEnabled(
        linkId: String,
        routineId: String,
        enabled: Boolean,
    ): FamilyResult<Routine>

    // --- digest, alerts, tasks ---
    suspend fun digestToday(linkId: String): FamilyResult<FamilyDigest>

    suspend fun alerts(linkId: String? = null): FamilyResult<List<FamilyAlert>>

    suspend fun markSeen(alertId: String): FamilyResult<Unit>

    suspend fun helperTask(
        linkId: String,
        taskId: String,
    ): FamilyResult<HelperTask>

    // --- help ---

    /** Owner: asks every active helper with alerts.help (or one, with [linkId]). Returns how many it reached. */
    suspend fun askForHelp(
        text: String? = null,
        taskId: String? = null,
        linkId: String? = null,
    ): FamilyResult<Int>

    suspend fun myHelpRequests(): FamilyResult<List<HelpRequest>>

    suspend fun closeHelp(id: String): FamilyResult<Unit>

    suspend fun helpForMe(includeClosed: Boolean = false): FamilyResult<List<HelpRequest>>

    suspend fun reply(
        helpId: String,
        text: String,
    ): FamilyResult<Unit>

    /** Returns the words the server heard, to show the helper what was sent. */
    suspend fun replyByVoice(
        helpId: String,
        recording: Recording,
    ): FamilyResult<String>

    /** Owner: alerts every active helper. Returns how many. */
    suspend fun sos(): FamilyResult<Int>
}
