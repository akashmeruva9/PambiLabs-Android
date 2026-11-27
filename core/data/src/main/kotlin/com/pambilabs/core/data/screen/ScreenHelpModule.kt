package com.pambilabs.core.data.screen

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ScreenHelpModule {
    @Binds
    abstract fun bindRepository(impl: BackendScreenHelpRepository): ScreenHelpRepository

    @Binds
    abstract fun bindPrefs(impl: DataStoreBubblePrefs): BubblePrefs
}

/** How another part of the app asks the main screen to open a chat (used by "Do this for me"). */
object AppIntents {
    /** Extra on the app's launch intent: the id of the chat to open. */
    const val EXTRA_OPEN_CHAT = "com.pambilabs.extra.OPEN_CHAT"
}
