package com.pambilabs.core.data.bills

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class BillsModule {
    @Binds
    abstract fun bindRepository(impl: BackendBillsRepository): BillsRepository
}
