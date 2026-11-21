package com.pambilabs.core.data.account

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
    // The backend has no profile or consent endpoints yet, so these two stay stand-ins.
    @Binds
    abstract fun bindAccountRepository(impl: FakeAccountRepository): AccountRepository

    companion object {
        @Provides
        @Singleton
        fun provideDeviceRepository(
            api: PambiApi,
            sessions: SessionStore,
        ): DeviceRepository = BackendDeviceRepository(api, sessions)
    }
}
