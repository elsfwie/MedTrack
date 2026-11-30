package com.example.medtrack.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.medtrack.MedTrackApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch

class PatientAlarmWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app =
            applicationContext as MedTrackApplication

        return try {
            app.patientAlarmCoordinator.reconcile()
            Result.success()
        } catch (_: TimeoutCancellationException) {
            Result.retry()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(
                "PatientAlarm",
                "Recovery failed.",
                exception
            )

            if (runAttemptCount < 5) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
}

object PatientAlarmWork {
    fun enqueue(context: Context) =
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                "patient-alarm-reconcile",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<PatientAlarmWorker>()
                    .build()
            )

    fun periodic(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                "patient-alarm-periodic",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PatientAlarmWorker>(
                    6,
                    TimeUnit.HOURS
                ).build()
            )
    }
}

class PatientAlarmRestoreReceiver :
    BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        if (intent.action !in actions) {
            return
        }

        val result = goAsync()

        scope.launch {
            try {
                PatientAlarmWork.enqueue(
                    context.applicationContext
                )
                    .result
                    .get(5, TimeUnit.SECONDS)
            } catch (exception: Exception) {
                Log.e(
                    "PatientAlarm",
                    "Cannot enqueue restoration.",
                    exception
                )
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        )

        private val actions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
    }
}