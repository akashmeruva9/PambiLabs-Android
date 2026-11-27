package com.pambilabs.core.data.network

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.pambilabs.core.data.chat.DataStoreStreamState
import com.pambilabs.core.data.chat.StreamState
import com.pambilabs.core.data.config.AppConfig
import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.session.EncryptedSessionStore
import com.pambilabs.core.data.session.KeystoreSecretBox
import com.pambilabs.core.data.session.SecretBox
import com.pambilabs.core.data.session.SessionRepository
import com.pambilabs.core.data.session.SessionStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class NetworkModule {
    @Binds
    abstract fun bindNetworkMonitor(impl: ConnectivityManagerNetworkMonitor): NetworkMonitor

    companion object {
        @Provides
        @Singleton
        fun provideJson(): Json =
            Json {
                // A newer backend may add fields; an older app must not crash on them.
                ignoreUnknownKeys = true
            }

        @Provides
        @Singleton
        fun provideSecretBox(): SecretBox = KeystoreSecretBox()

        @Provides
        @Singleton
        fun provideSessionStore(
            dataStore: DataStore<Preferences>,
            box: SecretBox,
        ): SessionStore = EncryptedSessionStore(dataStore, box)

        @Provides
        @Singleton
        fun provideStreamState(dataStore: DataStore<Preferences>): StreamState = DataStoreStreamState(dataStore)

        // TODO: certificate pinning, once the API hostnames have certificates to pin (CLAUDE.md rule 6).
        @Provides
        @Singleton
        fun provideHttpClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(READ_SECONDS, TimeUnit.SECONDS)
                .build()

        /** The live stream sits idle between events, so it has no read timeout (the server pings every 15 s). */
        @Provides
        @Singleton
        @Named("stream")
        fun provideStreamClient(client: OkHttpClient): OkHttpClient =
            client
                .newBuilder()
                .readTimeout(0, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

        @Provides
        @Singleton
        fun provideOkHttpPambiApi(
            client: OkHttpClient,
            @Named("stream") streamClient: OkHttpClient,
            config: AppConfig,
            sessions: SessionStore,
            session: SessionRepository,
            json: Json,
            @ApplicationScope scope: CoroutineScope,
        ): OkHttpPambiApi =
            OkHttpPambiApi(
                client = client,
                streamClient = streamClient,
                baseUrl = config.apiBaseUrl.toHttpUrl(),
                sessions = sessions,
                json = json,
                onSignedOut = { scope.launch { session.markSignedOut() } },
            )

        @Provides
        fun providePambiApi(api: OkHttpPambiApi): PambiApi = api

        @Provides
        fun provideConnectionsApi(api: OkHttpPambiApi): ConnectionsApi = api

        @Provides
        fun provideBillsApi(api: OkHttpPambiApi): BillsApi = api

        @Provides
        fun provideRoutinesApi(api: OkHttpPambiApi): RoutinesApi = api

        @Provides
        fun provideScreenApi(api: OkHttpPambiApi): ScreenApi = api

        @Provides
        fun provideScamApi(api: OkHttpPambiApi): ScamApi = api

        @Provides
        fun provideHealthApi(api: OkHttpPambiApi): HealthApi = api

        @Provides
        fun provideFamilyApi(api: OkHttpPambiApi): FamilyApi = api

        private const val CONNECT_SECONDS = 15L
        private const val READ_SECONDS = 30L
    }
}
