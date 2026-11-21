package com.pambilabs.core.data.auth

import com.pambilabs.core.data.chat.StreamState
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.session.SessionStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object AuthModule {
    @Provides
    @Singleton
    fun provideAuthRepository(
        api: PambiApi,
        sessions: SessionStore,
        stream: StreamState,
    ): AuthRepository = BackendAuthRepository(api, sessions, stream)
}
