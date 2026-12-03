package com.example.medtrack.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.medtrack.MainActivity
import com.example.medtrack.R

object PatientAlarmNotification {
    const val CHANNEL =
        "patient_alarm_sound_v1"

    const val ID = 7001

    fun createChannel(context: Context) {
        val manager =
            context.getSystemService(
                NotificationManager::class.java
            )

        val channel = NotificationChannel(
            CHANNEL,
            "Alarm jadwal pasien",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description =
                "Alarm aktif untuk jadwal pasien."

            // Suara dikelola service agar tidak berbunyi ganda.
            setSound(null, null)
        }

        manager.createNotificationChannel(channel)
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

    // notif saat app terbuka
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
            .setSmallIcon(R.drawable.ic_patient_alarm)
            .setContentTitle("Pengingat jadwal obat")
            .setContentText("Waktunya minum obat.")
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
        onlyAlertOnce: Boolean = true
    ): Notification {
        val open = PendingIntent.getActivity(
            context,
            ID,
            Intent(
                context,
                MainActivity::class.java
            ).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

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
        val shortText = if (cleanLabel != null) {
            "Segera minum obat untuk $cleanLabel."
        } else {
            "Segera minum obat Anda sekarang."
        }
        val bigText = if (cleanLabel != null) {
            "Segera minum obat untuk $cleanLabel.\nTandai centang (✓) atau silang (✕) di MedTrack untuk mematikan alarm."
        } else {
            "Segera minum obat Anda sekarang.\nTandai centang (✓) atau silang (✕) di MedTrack untuk mematikan alarm."
        }

        return NotificationCompat.Builder(
            context,
            CHANNEL
        )
            .setSmallIcon(R.drawable.ic_patient_alarm)
            .setContentTitle("Waktunya Minum Obat")
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .addAction(0, "Snooze 5 menit", snoozePendingIntent)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }
}