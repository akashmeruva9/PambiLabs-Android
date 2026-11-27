package com.pambilabs.core.data.voice

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class VoiceModule {
    @Binds
    abstract fun bindVoiceRecorder(impl: MediaRecorderVoiceRecorder): VoiceRecorder

    @Binds
    abstract fun bindAudioPlayer(impl: MediaPlayerAudioPlayer): AudioPlayer

    @Binds
    abstract fun bindSpeakReplies(impl: DataStoreSpeakReplies): SpeakReplies

    @Binds
    abstract fun bindLocalSpeaker(impl: AndroidLocalSpeaker): LocalSpeaker
}
