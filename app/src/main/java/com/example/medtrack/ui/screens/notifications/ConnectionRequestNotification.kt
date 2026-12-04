package com.example.medtrack.ui.screens.notifications

import android.Manifest
import android.annotation.SuppressLint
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
import com.example.medtrack.notification.MedTrackNotificationBranding

object ConnectionRequestNotification {

    private const val CHANNEL_ID = "caregiver_connection_requests_v1"
    private const val NOTIFICATION_ID = 9001

    private fun ensureChannel(context: Context): NotificationManager? {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return null
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Caregiver connection requests",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when another caregiver sends a connection request."
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
        return manager
    }

    private fun canPost(context: Context, manager: NotificationManager): Boolean {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }

        val channel = manager.getNotificationChannel(CHANNEL_ID) ?: return false
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    fun show(
        context: Context,
        connectionId: String,
        caregiverName: String
    ) {
        val cleanName = caregiverName.trim().ifEmpty { "A caregiver" }
        postNotification(
            context = context,
            tag = "conn_$connectionId",
            requestCode = connectionId.hashCode(),
            title = "New Connection Request",
            message = "$cleanName wants to connect with you. Open Notifications to accept or decline."
        )
    }

    @SuppressLint("MissingPermission")
    fun showAccepted(
        context: Context,
        connectionId: String,
        caregiverName: String
    ) {
        val cleanName = caregiverName.trim().ifEmpty { "A caregiver" }
        postNotification(
            context = context,
            tag = "conn_accepted_$connectionId",
            requestCode = ("accepted_$connectionId").hashCode(),
            title = "Connection Accepted",
            message = "$cleanName accepted your connection request."
        )
    }

    @SuppressLint("MissingPermission")
    private fun postNotification(
        context: Context,
        tag: String,
        requestCode: Int,
        title: String,
        message: String
    ) {
        val appContext = context.applicationContext
        val manager = ensureChannel(appContext) ?: return
        if (!canPost(appContext, manager)) return

        val openIntent = PendingIntent.getActivity(
            appContext,
            requestCode,
            Intent(appContext, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_medtrack_notification)
            .setLargeIcon(MedTrackNotificationBranding.largeIcon(appContext))
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()

        try {
            manager.notify(tag, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }
}
