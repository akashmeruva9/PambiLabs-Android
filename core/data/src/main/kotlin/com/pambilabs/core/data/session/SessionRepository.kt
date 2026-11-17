package com.pambilabs.core.data.session

import kotlinx.coroutines.flow.Flow

/** Local session facts. No credentials or tokens are kept here. */
interface SessionRepository {
    /** True once sign-up (phone, name, consent, device registration) finished. */
    val isOnboarded: Flow<Boolean>

    suspend fun isOnboardedNow(): Boolean

    suspend fun markOnboarded()
}
