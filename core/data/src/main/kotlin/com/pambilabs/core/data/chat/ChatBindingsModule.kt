package com.pambilabs.core.data.chat

import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.task.OfflineFirstTaskRepository
import com.pambilabs.core.data.task.TaskRepository
import com.pambilabs.core.database.ChatMessageDao
import com.pambilabs.core.database.TaskDao
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ChatBindingsModule {
    @Binds
    abstract fun bindTaskRepository(impl: OfflineFirstTaskRepository): TaskRepository

    companion object {
        @Provides
        @Singleton
        fun provideChatRemote(
            api: PambiApi,
            sessions: SessionStore,
            state: StreamState,
            network: NetworkMonitor,
            json: Json,
        ): ChatRemote =
            BackendChatRemote(
                api = api,
                sessions = sessions,
                state = state,
                signedIn = sessions.isSignedIn,
                online = network.isOnline,
                clock = System::currentTimeMillis,
                json = json,
            )

        @Provides
        @Singleton
        fun provideChatRepository(
            dao: ChatMessageDao,
            taskDao: TaskDao,
            remote: ChatRemote,
            network: NetworkMonitor,
            @ApplicationScope scope: CoroutineScope,
        ): ChatRepository =
            OfflineFirstChatRepository(
                dao = dao,
                taskDao = taskDao,
                remote = remote,
                network = network,
                scope = scope,
                clock = System::currentTimeMillis,
                newId = { UUID.randomUUID().toString() },
            )
    }
}
