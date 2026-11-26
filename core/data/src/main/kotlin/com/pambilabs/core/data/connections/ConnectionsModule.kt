package com.pambilabs.core.data.connections

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ConnectionsModule {
    @Binds
    abstract fun bindRepository(impl: BackendConnectionsRepository): ConnectionsRepository

    @Binds
    abstract fun bindFileReader(impl: ContentResolverFileReader): PickedFileReader
}
