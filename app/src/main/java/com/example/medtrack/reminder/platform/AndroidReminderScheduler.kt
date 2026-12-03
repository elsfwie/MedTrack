package com.example.medtrack.reminder.platform

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import com.example.medtrack.reminder.ReminderCandidate
import com.example.medtrack.reminder.ReminderKey

class AndroidReminderScheduler(
    context: Context
) : ReminderAlarmPort {

    private val appContext = context.applicationContext

    private val alarmManager =
        appContext.getSystemService(AlarmManager::class.java)

    fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()

    @SuppressLint("ScheduleExactAlarm")
    override fun schedule(candidate: ReminderCandidate): Boolean {
        val intent = ReminderIntents.fillCandidate(
            ReminderIntents.alarmIntent(
                appContext,
                candidate.key
            ),
            candidate
        )

        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAt = maxOf(
            candidate.triggerAtMillis,
            System.currentTimeMillis() + 1_000L
        )

        return try {
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
            true
        } catch (_: SecurityException) {
            try {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
                true
            } catch (_: Exception) {
                cancel(candidate.key)
                false
            }
        }
    }

    override fun cancel(key: ReminderKey) {
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            0,
            ReminderIntents.alarmIntent(appContext, key),
            PendingIntent.FLAG_NO_CREATE or
                    PendingIntent.FLAG_IMMUTABLE
        ) ?: return

        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }
}