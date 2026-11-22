package com.pambilabs.core.data.account

import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.session.SessionStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AccountModule {
    @Binds
    abstract fun bindPaymentsPrompt(impl: DataStorePaymentsPrompt): PaymentsPrompt

    companion object {
        @Provides
        @Singleton
        fun provideAccountRepository(
            api: PambiApi,
            locations: LocationProvider,
        ): AccountRepository = BackendAccountRepository(api, locations)

        @Provides
        @Singleton
        fun provideDeviceRepository(
            api: PambiApi,
            sessions: SessionStore,
        ): DeviceRepository = BackendDeviceRepository(api, sessions)
    }
}
