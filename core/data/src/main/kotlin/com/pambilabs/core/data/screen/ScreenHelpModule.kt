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

    /** Extra with [EXTRA_OPEN_CHAT]: words typed into the new chat's box. Not sent: the user reads and sends them. */
    const val EXTRA_CHAT_DRAFT = "com.pambilabs.extra.CHAT_DRAFT"

    /**
     * Extra on the app's launch intent: the id of a scam check to report (the bubble's "Report scam"). The app opens
     * the check and the "Report it with Pambi" sheet on it; nothing is reported until the user confirms there.
     */
    const val EXTRA_SCAM_REPORT = "com.pambilabs.extra.SCAM_REPORT"
}
