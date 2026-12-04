package com.example.medtrack.alarm

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.medtrack.MainActivity
import com.example.medtrack.R
import com.example.medtrack.notification.MedTrackNotificationBranding

object PatientAlarmNotification {
    const val CHANNEL =
        "patient_alarm_sound_v1"

    const val CHANNEL_SILENT_FG =
        "patient_alarm_silent_fg_v1"

    const val ID = 7001

    fun createChannel(context: Context) {
        val manager =
            context.getSystemService(
                NotificationManager::class.java
            )

        val lockScreenChannel = NotificationChannel(
            CHANNEL,
            "Alarm jadwal pasien",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alarm fullscreen saat layar terkunci."
            setSound(null, null)
        }

        val silentFgChannel = NotificationChannel(
            CHANNEL_SILENT_FG,
            "Layanan alarm aktif",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Menjaga alarm fullscreen tetap aktif tanpa popup banner."
            setSound(null, null)
            enableVibration(false)
        }

        manager.createNotificationChannel(lockScreenChannel)
        manager.createNotificationChannel(silentFgChannel)
    }

    fun isScreenLockedOrOff(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java)
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        val screenOff = powerManager?.isInteractive == false
        val locked = keyguardManager?.isKeyguardLocked == true
        return screenOff || locked
    }

    fun allowed(context: Context): Boolean {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val manager =
            context.getSystemService(
                NotificationManager::class.java
            )

        val channel =
            manager.getNotificationChannel(CHANNEL)
                ?: return false

        return NotificationManagerCompat
            .from(context)
            .areNotificationsEnabled() &&
                channel.importance !=
                NotificationManager.IMPORTANCE_NONE
    }

    // notif saat app terbuka (legacy helper)
    fun showInApp(context: Context) {
        if (!allowed(context)) return

        val open = PendingIntent.getActivity(
            context,
            ID + 1,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_medtrack_notification)
            .setLargeIcon(MedTrackNotificationBranding.largeIcon(context))
            .setContentTitle("Medication Reminder")
            .setContentText("Time to take your medicine.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(ID + 1, notification)
        } catch (_: SecurityException) {
        }
    }

    fun build(
        context: Context,
        medicineLabel: String? = null,
        activeOccurrenceIds: Collection<String> = emptyList(),
        onlyAlertOnce: Boolean = true,
        useFullScreenIntent: Boolean = isScreenLockedOrOff(context)
    ): Notification {
        createChannel(context)

        val snoozeIntent = Intent(context, PatientAlarmReceiver::class.java)
            .setAction(PatientAlarmScheduler.ACTION_SNOOZE)
            .putStringArrayListExtra(
                PatientAlarmScheduler.EXTRA_IDS,
                ArrayList(activeOccurrenceIds)
            )

        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            ID + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val cleanLabel = medicineLabel?.trim()?.takeIf { it.isNotEmpty() }

        val fullScreenIntent = Intent(context, PatientAlarmActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
            .putExtra(PatientAlarmActivity.EXTRA_MEDICINE_LABEL, cleanLabel.orEmpty())
            .putStringArrayListExtra(
                PatientAlarmScheduler.EXTRA_IDS,
                ArrayList(activeOccurrenceIds)
            )

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            ID + 3,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val titleText = cleanLabel ?: "Medication Reminder"
        val shortText = "Time to take your medicine."

        val channelId = if (useFullScreenIntent) CHANNEL else CHANNEL_SILENT_FG
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_medtrack_notification)
            .setLargeIcon(MedTrackNotificationBranding.largeIcon(context))
            .setContentTitle(titleText)
            .setContentText(shortText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(
                if (useFullScreenIntent) NotificationCompat.PRIORITY_MAX
                else NotificationCompat.PRIORITY_LOW
            )
            .setContentIntent(fullScreenPendingIntent)
            .addAction(0, "Snooze 5 mins", snoozePendingIntent)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (useFullScreenIntent) {
            builder.setFullScreenIntent(fullScreenPendingIntent, true)
        }

        return builder.build()
    }
}
