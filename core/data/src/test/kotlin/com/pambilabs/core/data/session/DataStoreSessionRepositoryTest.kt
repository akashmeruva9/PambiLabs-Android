package com.pambilabs.core.data.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DataStoreSessionRepositoryTest {
    @TempDir
    lateinit var dir: File

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(dir, "s.preferences_pb") } }
    private val repo by lazy { DataStoreSessionRepository(store) }

    @AfterEach
    fun stop() = scope.cancel()

    @Test
    fun `onboarded with no stored session is not onboarded`() =
        runBlocking {
            // What an upgrade from the fake sign-in build leaves behind.
            store.edit { it[booleanPreferencesKey("onboarded")] = true }

            assertFalse(repo.isOnboardedNow())
        }

    @Test
    fun `onboarded with a stored session is onboarded`() =
        runBlocking {
            store.edit {
                it[booleanPreferencesKey("onboarded")] = true
                it[booleanPreferencesKey("signed_in")] = true
            }

            assertTrue(repo.isOnboardedNow())
        }

    @Test
    fun `a session that ended sends the user back through sign-in`() =
        runBlocking {
            store.edit {
                it[booleanPreferencesKey("onboarded")] = true
                it[booleanPreferencesKey("signed_in")] = true
            }

            repo.markSignedOut()

            assertFalse(repo.isOnboardedNow())
        }
}
