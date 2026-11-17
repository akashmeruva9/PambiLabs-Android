package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthResult

/** What the user explicitly agreed to. Each is a separate, specific purpose (DPDP). */
enum class ConsentType {
    /** Accepts the Terms and the Privacy Policy. */
    TermsAndPrivacy,

    /** Lets Pambi store details the user gives it (addresses, travellers, preferences) to complete tasks. */
    StoreProfileForTasks,
}

interface AccountRepository {
    suspend fun saveName(name: String): AuthResult<Unit>

    /** Records consent with the version of the text the user saw, so it can be proven later. */
    suspend fun recordConsents(consents: Set<ConsentType>): AuthResult<Unit>
}
