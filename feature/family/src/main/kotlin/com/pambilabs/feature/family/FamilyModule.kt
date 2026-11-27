package com.pambilabs.feature.family

import android.content.Context
import android.media.AudioManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant

/** The time now; a fake in tests. */
fun interface FamilyClock {
    fun now(): Instant
}

/** Whether the phone is in a call right now. AudioManager.getMode needs no permission. */
fun interface CallCheck {
    fun inCall(): Boolean
}

@Module
@InstallIn(ViewModelComponent::class)
internal object FamilyModule {
    @Provides
    fun provideFamilyClock(): FamilyClock = FamilyClock { Instant.now() }

    @Provides
    fun provideCallCheck(
        @ApplicationContext context: Context,
    ): CallCheck =
        CallCheck {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val mode = audio?.mode
            mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
        }
}
