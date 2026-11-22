package com.pambilabs.core.data.location

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class LocationModule {
    @Binds
    abstract fun bindLocationProvider(impl: AndroidLocationProvider): LocationProvider

    @Binds
    abstract fun bindAddressLookup(impl: GeocoderAddressLookup): AddressLookup

    @Binds
    abstract fun bindLocationExplained(impl: DataStoreLocationExplained): LocationExplained
}
