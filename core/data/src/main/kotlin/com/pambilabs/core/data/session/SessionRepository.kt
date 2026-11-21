package com.pambilabs.core.data.session

import kotlinx.coroutines.flow.Flow

/** Local session facts. The tokens themselves are in the encrypted SessionStore, not here. */
interface SessionRepository {
    /** True once sign-up (phone, name, consent, device registration) finished. */
    val isOnboarded: Flow<Boolean>

    suspend fun isOnboardedNow(): Boolean

    suspend fun markOnboarded()

    /** The session ended (the backend refused to renew it): the user goes through sign-in again. */
    suspend fun markSignedOut()
}
