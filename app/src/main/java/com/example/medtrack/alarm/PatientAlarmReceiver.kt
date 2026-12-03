package com.example.medtrack.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.medtrack.MedTrackApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PatientAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        when (intent.action) {
            PatientAlarmScheduler.ACTION -> handleAlarmFire(context, intent)
            PatientAlarmScheduler.ACTION_SNOOZE -> handleSnooze(context, intent)
        }
    }

    private fun handleAlarmFire(
        context: Context,
        intent: Intent
    ) {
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

    private fun handleSnooze(
        context: Context,
        intent: Intent
    ) {
        val ids = intent.getStringArrayListExtra(PatientAlarmScheduler.EXTRA_IDS)
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

        val result = goAsync()
        val app = context.applicationContext as MedTrackApplication

        scope.launch {
            try {
                app.patientAlarmCoordinator.snooze(ids)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e("PatientAlarm", "Cannot snooze alarm.", exception)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        )
    }
}
