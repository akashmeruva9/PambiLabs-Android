package com.pambilabs.feature.explore

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import java.time.Clock

@Module
@InstallIn(ViewModelComponent::class)
internal object ExploreModule {
    /** The phone's clock and time zone: "today", "tomorrow" and which workflows are new. */
    @Provides
    fun provideClock(): Clock = Clock.systemDefaultZone()
}
