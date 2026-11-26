package com.pambilabs.core.data.routines

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class RoutinesModule {
    @Binds
    abstract fun bindRepository(impl: BackendRoutinesRepository): RoutinesRepository
}
