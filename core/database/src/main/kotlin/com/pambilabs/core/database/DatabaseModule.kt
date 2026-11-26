package com.pambilabs.core.database

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): PambiDatabase = Room.databaseBuilder(context, PambiDatabase::class.java, "pambi.db").build()

    @Provides
    fun provideChatMessageDao(db: PambiDatabase): ChatMessageDao = db.chatMessageDao()

    @Provides
    fun provideTaskDao(db: PambiDatabase): TaskDao = db.taskDao()

    @Provides
    fun provideActivityStepDao(db: PambiDatabase): ActivityStepDao = db.activityStepDao()
}
