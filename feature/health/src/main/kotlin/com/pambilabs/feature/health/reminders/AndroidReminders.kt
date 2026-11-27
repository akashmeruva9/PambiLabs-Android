package com.pambilabs.feature.health.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.feature.health.R
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Whether reminders can ring on the minute. Without the "Alarms & reminders" access they ring within minutes. */
object ExactAlarms {
    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** The system screen where the user can allow exact alarms for this app (Android 12+). */
    fun settingsIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(
                android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                "package:${context.packageName}".toUri(),
            )
        } else {
            null
        }
}

/**
 * Alarms through AlarmManager. Exact and allowed while the phone dozes when the user allowed exact alarms;
 * otherwise a doze-safe inexact alarm, which Android may delay by a few minutes.
 */
internal class AndroidAlarmPort(
    private val context: Context,
) : AlarmPort {
    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun set(alarm: Alarm) {
        val intent = pending(alarm.key, alarm.atMillis, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (ExactAlarms.allowed(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.atMillis, intent)
                return
            } catch (_: SecurityException) {
                // The access was taken away between the check and the call: fall back below.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.atMillis, intent)
    }

    override fun cancel(key: String) {
        pending(key, 0L, PendingIntent.FLAG_NO_CREATE)?.let {
            manager.cancel(it)
            it.cancel()
        }
    }

    private fun pending(
        key: String,
        atMillis: Long,
        flag: Int,
    ): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION)
                // The key in the data keeps each alarm's PendingIntent apart; it holds only ids and a time.
                .setData(
                    Uri
                        .Builder()
                        .scheme(SCHEME)
                        .opaquePart(key)
                        .build(),
                ).putExtra(ReminderReceiver.EXTRA_KEY, key)
                .putExtra(ReminderReceiver.EXTRA_AT, atMillis),
            flag or PendingIntent.FLAG_IMMUTABLE,
        )

    private companion object {
        const val SCHEME = "pambi-reminder"
    }
}

/**
 * The reminder notification. By default it says only "Time for your medicine", with no name, and on the lock
 * screen even less (VISIBILITY_PRIVATE with a public version). The name is added only when the user turned on
 * "Show medicine names in reminders". It opens the app; it has no action that does anything on its own.
 */
internal class AndroidReminderNotifier(
    private val context: Context,
) : ReminderNotifier {
    override fun notify(
        course: ReminderCourse,
        key: String,
        showName: Boolean,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val open =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
        val title = context.getString(R.string.reminder_notification_title)
        val generic = context.getString(R.string.reminder_notification_text)
        val text =
            if (showName) {
                val what = listOfNotNull(course.medicine, course.strength).joinToString(" ")
                course.dose?.let { context.getString(R.string.reminder_notification_named_dose, what, it) }
                    ?: context.getString(R.string.reminder_notification_named, what)
            } else {
                generic
            }
        val public =
            NotificationCompat
                .Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_medicine)
                .setContentTitle(title)
                .setContentText(generic)
                .build()
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_medicine)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(public)
                .setAutoCancel(true)
                .apply { if (open != null) setContentIntent(open) }
                .build()
        NotificationManagerCompat.from(context).notify(key.hashCode(), notification)
    }

    companion object {
        const val CHANNEL = "medicine_reminders"

        fun ensureChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = context.getString(R.string.reminder_channel_description) },
            )
        }
    }
}

/** A reminder alarm rang: remind, and set the next one. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var reminders: MedicineReminders

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION) return
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val at = intent.getLongExtra(EXTRA_AT, 0L)
        val pending = goAsync()
        scope.launch {
            try {
                reminders.onAlarm(key, at)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.pambilabs.health.MEDICINE_REMINDER"
        const val EXTRA_KEY = "key"
        const val EXTRA_AT = "at"
    }
}

/**
 * The phone restarted, its clock or time zone changed, the app was updated, or exact alarms were allowed or taken
 * away: set every reminder again from the phone's own copy. No network is needed.
 */
@AndroidEntryPoint
class RescheduleReceiver : BroadcastReceiver() {
    @Inject lateinit var reminders: MedicineReminders

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in ACTIONS) return
        val pending = goAsync()
        scope.launch {
            try {
                reminders.rescheduleAll()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                // AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED, API 31; the string works on all.
                "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
            )
    }
}

@dagger.Module
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
internal object RemindersModule {
    @dagger.Provides
    @javax.inject.Singleton
    fun provideReminderStore(
        @ApplicationContext context: Context,
        json: kotlinx.serialization.json.Json,
    ): ReminderStore = DataStoreReminderStore(DataStoreReminderStore.create(context), json)

    @dagger.Provides
    @javax.inject.Singleton
    fun provideMedicineReminders(
        @ApplicationContext context: Context,
        repository: com.pambilabs.core.data.health.HealthRepository,
        store: ReminderStore,
    ): MedicineReminders =
        MedicineReminders(
            repository = repository,
            store = store,
            scheduler = ReminderScheduler(AndroidAlarmPort(context)),
            notifier = AndroidReminderNotifier(context),
            // The phone's time zone at each call, so a time zone change is picked up.
            now = { java.time.ZonedDateTime.now() },
        )
}
