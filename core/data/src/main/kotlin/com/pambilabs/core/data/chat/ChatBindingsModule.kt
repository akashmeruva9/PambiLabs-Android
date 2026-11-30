package com.pambilabs.core.data.chat

import com.pambilabs.core.data.app.AppForeground
import com.pambilabs.core.data.app.WhoSpeaks
import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.HealthEvents
import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.secret.SecretRequests
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.task.OfflineFirstTaskRepository
import com.pambilabs.core.data.task.TaskRepository
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.database.ActivityStepDao
import com.pambilabs.core.database.ChatMessageDao
import com.pambilabs.core.database.TaskDao
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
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
            locations: LocationProvider,
            secrets: SecretRequests,
            emergencies: EmergencyAlerts,
            healthEvents: HealthEvents,
            family: FamilyEvents,
        ): ChatRemote =
            BackendChatRemote(
                api = api,
                sessions = sessions,
                state = state,
                signedIn = sessions.isSignedIn,
                online = network.isOnline,
                clock = System::currentTimeMillis,
                json = json,
                locations = locations,
                secrets = secrets,
                emergencies = emergencies,
                healthEvents = healthEvents,
                family = family,
            )

        @Provides
        @Singleton
        fun provideChatRepository(
            dao: ChatMessageDao,
            taskDao: TaskDao,
            activityDao: ActivityStepDao,
            remote: ChatRemote,
            player: AudioPlayer,
            speakReplies: SpeakReplies,
            network: NetworkMonitor,
            @ApplicationScope scope: CoroutineScope,
            foreground: AppForeground,
            bubble: BubblePrefs,
        ): ChatRepository =
            OfflineFirstChatRepository(
                dao = dao,
                taskDao = taskDao,
                activityDao = activityDao,
                remote = remote,
                player = player,
                speakReplies = speakReplies,
                network = network,
                scope = scope,
                clock = System::currentTimeMillis,
                newId = { UUID.randomUUID().toString() },
                appMaySpeak = { WhoSpeaks.app(foreground.inFront.value, bubble.enabled.first()) },
            )
    }
}
