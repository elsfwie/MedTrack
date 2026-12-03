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

    fun build(context: Context): Notification {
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

        return NotificationCompat.Builder(
            context,
            CHANNEL
        )
            .setSmallIcon(R.drawable.ic_patient_alarm)
            .setContentTitle("Pengingat jadwal obat")
            .setContentText(
                "Buka MedTrack untuk menghentikan suara alarm."
            )
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(open)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
    }
}