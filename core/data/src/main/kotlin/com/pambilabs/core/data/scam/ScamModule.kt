package com.pambilabs.core.data.scam

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ScamModule {
    @Binds
    abstract fun bindRepository(impl: BackendScamRepository): ScamRepository
}
