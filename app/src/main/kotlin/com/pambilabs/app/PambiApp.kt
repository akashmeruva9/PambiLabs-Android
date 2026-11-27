package com.pambilabs.app

import android.app.Application
import android.os.StrictMode
import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.session.SessionRepository
import com.pambilabs.feature.health.reminders.MedicineReminders
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PambiApp : Application() {
    @Inject lateinit var secretNotifier: SecretNotifier

    @Inject lateinit var reminders: MedicineReminders

    @Inject lateinit var session: SessionRepository

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        secretNotifier.start(this)
        // Medicine reminders follow the schedule kept on the server; with no network the phone keeps what it has.
        scope.launch { if (session.isOnboardedNow()) reminders.sync() }
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy
                    .Builder()
                    .detectAll()
                    .penaltyLog()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy
                    .Builder()
                    .detectAll()
                    .penaltyLog()
                    .build(),
            )
        }
    }
}
