package com.example.medtrack.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

class PatientAlarmScheduler(
    context: Context
) {
    private val context =
        context.applicationContext

    private val manager =
        context.getSystemService(AlarmManager::class.java)

    fun allowed(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
                manager.canScheduleExactAlarms()

    private fun intent(id: String): Intent =
        Intent(
            context,
            PatientAlarmReceiver::class.java
        )
            .setAction(ACTION)
            .setData(
                Uri.Builder()
                    .scheme("medtrack")
                    .authority("patient-alarm")
                    .appendPath(id)
                    .build()
            )
            .putExtra(EXTRA_ID, id)

    @SuppressLint("ScheduleExactAlarm")
    fun schedule(
        id: String,
        time: Long
    ): Boolean {
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent(id),
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val at = maxOf(
            time,
            System.currentTimeMillis() + 1_000
        )

        return try {
            if (allowed()) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    at,
                    pending
                )
            } else {
                // cadangan tanpa izin exact
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    at,
                    pending
                )
            }

            true
        } catch (_: SecurityException) {
            // cadangan tanpa izin exact
            manager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                pending
            )
            true
        }
    }

    fun cancel(id: String) {
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent(id),
            PendingIntent.FLAG_NO_CREATE or
                    PendingIntent.FLAG_IMMUTABLE
        ) ?: return

        manager.cancel(pending)
        pending.cancel()
    }

    companion object {
        const val ACTION =
            "com.example.medtrack.PATIENT_ALARM"

        const val ACTION_SNOOZE =
            "com.example.medtrack.PATIENT_ALARM_SNOOZE"

        const val EXTRA_ID =
            "occurrence_id"

        const val EXTRA_IDS =
            "occurrence_ids"
    }
}