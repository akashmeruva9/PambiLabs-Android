package com.pambilabs.core.i18n

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class I18nModule {
    @Binds
    abstract fun bindLocaleManager(impl: AppCompatLocaleManager): LocaleManager
}
