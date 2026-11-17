package com.pambilabs.core.data.account

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AccountModule {
    @Binds
    abstract fun bindAccountRepository(impl: FakeAccountRepository): AccountRepository

    @Binds
    abstract fun bindDeviceRepository(impl: FakeDeviceRepository): DeviceRepository
}
