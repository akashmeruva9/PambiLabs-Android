package com.pambilabs.feature.health

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class HealthFeatureModule {
    @Binds
    abstract fun bindPhotos(impl: AndroidPrescriptionPhotos): PrescriptionPhotos
}
