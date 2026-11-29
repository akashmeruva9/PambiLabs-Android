package com.pambilabs.app

import com.pambilabs.core.data.config.AppConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object AppConfigModule {
    @Provides
    fun provideAppConfig(): AppConfig =
        AppConfig(
            apiBaseUrl = BuildConfig.API_BASE_URL,
            webBaseUrl = BuildConfig.WEB_BASE_URL,
            supportEmail = BuildConfig.SUPPORT_EMAIL,
            versionName = BuildConfig.VERSION_NAME,
            // Debug builds only: the secure page may come from a backend on this computer over plain http.
            allowLocalHttp = BuildConfig.DEBUG,
        )
}
