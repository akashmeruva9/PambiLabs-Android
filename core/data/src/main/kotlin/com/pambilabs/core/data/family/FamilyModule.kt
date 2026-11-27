package com.pambilabs.core.data.family

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.pambilabs.core.data.network.FamilyApi
import com.pambilabs.core.data.session.KeystoreSecretBox
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.database.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object FamilyModule {
    @Provides
    @Singleton
    fun provideFamilyRepository(
        api: FamilyApi,
        sessions: SessionStore,
    ): FamilyRepository = BackendFamilyRepository(api, sessions) { UUID.randomUUID().toString() }

    @Provides
    @Singleton
    fun provideUiPrefs(
        api: FamilyApi,
        dataStore: DataStore<Preferences>,
    ): UiPrefsRepository = BackendUiPrefsRepository(api, dataStore)

    @Provides
    @Singleton
    fun provideCallContactStore(dataStore: DataStore<Preferences>): CallContactStore =
        // Its own Keystore key, apart from the session's.
        EncryptedCallContactStore(dataStore, KeystoreSecretBox(alias = "pambi_family_contact_key"))

    @Provides
    @Singleton
    fun provideWaitingTasks(dao: TaskDao): WaitingTasksRepository = RoomWaitingTasksRepository(dao)
}
