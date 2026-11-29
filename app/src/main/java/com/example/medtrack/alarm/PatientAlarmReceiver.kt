package com.example.medtrack.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

class PatientAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        if (
            intent.action != PatientAlarmScheduler.ACTION
        ) {
            return
        }

        val id = intent.getStringExtra(
            PatientAlarmScheduler.EXTRA_ID
        )?.takeIf {
            it.isNotBlank()
        } ?: return

        try {
            ContextCompat.startForegroundService(
                context,
                Intent(
                    context,
                    PatientAlarmService::class.java
                ).putExtra(
                    PatientAlarmScheduler.EXTRA_ID,
                    id
                )
            )
        } catch (exception: Exception) {
            Log.e(
                "PatientAlarm",
                "Cannot start alarm service.",
                exception
            )

            PatientAlarmWork.enqueue(context)
        }
    }
}