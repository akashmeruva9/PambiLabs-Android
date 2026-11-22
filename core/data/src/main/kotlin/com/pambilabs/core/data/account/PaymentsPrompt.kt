package com.pambilabs.core.data.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.pambilabs.core.data.auth.AuthResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Whether to offer, once, to set up UPI payments: until the user saves a UPI ID or says "Not now". */
interface PaymentsPrompt {
    /** True when no UPI ID is saved and the user has not dismissed the offer. False when it cannot be told. */
    suspend fun shouldShow(): Boolean

    suspend fun dismiss()
}

@Singleton
internal class DataStorePaymentsPrompt
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
        private val account: AccountRepository,
    ) : PaymentsPrompt {
        override suspend fun shouldShow(): Boolean {
            if (dataStore.data.first()[DISMISSED] == true) return false
            // Offline or signed out: say nothing rather than nag about something that may already be set up.
            val saved = account.upi() as? AuthResult.Success ?: return false
            return saved.value == null
        }

        override suspend fun dismiss() {
            dataStore.edit { it[DISMISSED] = true }
        }

        private companion object {
            val DISMISSED = booleanPreferencesKey("payments_prompt_dismissed")
        }
    }
