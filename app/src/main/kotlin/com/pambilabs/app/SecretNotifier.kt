package com.pambilabs.app

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pambilabs.core.data.app.WhoSpeaks
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.data.secret.SecretRequests
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts a notification when a task needs a one-time code or a site login while no Pambi screen is visible, so
 * the user can come back and enter it in the secure box. The notification names no site and no code (project
 * rule: notifications carry nothing personal). When the app is fully closed, a server push does this instead.
 */
@Singleton
class SecretNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val requests: SecretRequests,
        private val bubble: BubblePrefs,
    ) : Application.ActivityLifecycleCallbacks {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private var visible = 0

        fun start(app: Application) {
            app.registerActivityLifecycleCallbacks(this)
            scope.launch {
                requests.request.filterNotNull().collect { request ->
                    // With the bubble on, the bubble says "I need your OK" out loud: the notification is posted
                    // without a sound, so the user does not hear Pambi twice.
                    if (visible == 0) notify(request.kind, silent = !WhoSpeaks.app(false, bubble.enabled.first()))
                }
            }
        }

        private fun notify(
            kind: SecretKind,
            silent: Boolean,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(com.pambilabs.feature.chat.R.string.secret_notification_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
            val open =
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val body =
                context.getString(
                    if (kind == SecretKind.Otp) {
                        com.pambilabs.feature.chat.R.string.secret_notification_otp
                    } else {
                        com.pambilabs.feature.chat.R.string.secret_notification_login
                    },
                )
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(context.getString(com.pambilabs.feature.chat.R.string.secret_notification_title))
                    .setContentText(body)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setAutoCancel(true)
                    .setSilent(silent)
                    .setContentIntent(open)
                    .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }

        override fun onActivityStarted(activity: Activity) {
            visible++
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }

        override fun onActivityStopped(activity: Activity) {
            visible = (visible - 1).coerceAtLeast(0)
        }

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit

        private companion object {
            const val CHANNEL = "secret_requests"
            const val NOTIFICATION_ID = 4101
        }
    }
