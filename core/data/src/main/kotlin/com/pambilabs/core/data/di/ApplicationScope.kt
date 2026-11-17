package com.pambilabs.core.data.di

import javax.inject.Qualifier

/** A scope that lives as long as the process, for work that must outlive any screen (outbox flushing). */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
