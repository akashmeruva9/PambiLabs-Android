package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthResult

/** What the user explicitly agreed to. Each is a separate, specific purpose (DPDP). */
enum class ConsentType {
    /** Accepts the Terms and the Privacy Policy. */
    TermsAndPrivacy,

    /** Lets Pambi store details the user gives it (addresses, travellers, preferences) to complete tasks. */
    StoreProfileForTasks,

    /** Confirms the user is 18 or older. Only the confirmation is kept, never a date of birth. */
    AgeOver18,
}

interface AccountRepository {
    suspend fun saveName(name: String): AuthResult<Unit>

    /**
     * Saves an address (Home, Work ...) for the agent to use. The same label again replaces it. With [pinHere] the
     * phone's current position is saved with it (if the user allowed location), so Pambi can tell which saved
     * address the user is near.
     */
    suspend fun savePlace(
        place: SavedPlace,
        pinHere: Boolean,
    ): AuthResult<Unit>

    suspend fun places(): AuthResult<List<SavedPlace>>

    suspend fun deletePlace(id: String): AuthResult<Unit>

    /** The UPI ID the user pays with, masked; null when none is saved. */
    suspend fun upi(): AuthResult<SavedUpi?>

    /**
     * Saves the UPI ID Pambi types at checkouts. Each payment still needs the user's approval in Pambi, and then
     * their PIN in their UPI app; Pambi never sees or keeps the PIN.
     */
    suspend fun saveUpi(
        upiId: String,
        app: UpiApp,
    ): AuthResult<SavedUpi>

    suspend fun deleteUpi(): AuthResult<Unit>

    /** The name saved on the profile; empty when none is. */
    suspend fun profileName(): AuthResult<String>

    /** Records consent with the version of the text the user saw, so it can be proven later. */
    suspend fun recordConsents(consents: Set<ConsentType>): AuthResult<Unit>
}
