package com.example.medtrack.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.PatientMedicationAccessDenied
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class PatientAlarmWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as MedTrackApplication

        return try {
            app.patientAlarmCoordinator.reconcile()
            Result.success()
        } catch (_: TimeoutCancellationException) {
            Result.retry()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e("PatientAlarm", "Alarm recovery failed.", exception)

            if (runAttemptCount < 5) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
}

class PatientScheduleSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as MedTrackApplication

        val session = withTimeoutOrNull(4_000L) {
            app.authRepository.sessionState.first {
                it !is AuthSession.Checking
            }
        } ?: return Result.retry()

        val user = (session as? AuthSession.SignedIn)?.user
            ?: return Result.success()

        if (user.role != UserRole.PATIENT) {
            return Result.success()
        }

        // jadwalkan sinkron berikutnya
        PatientAlarmWork.syncTicker(applicationContext)

        return try {
            app.patientAlarmSchedules.refresh(user)
            Result.success()
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: PatientMedicationAccessDenied) {
            // Repository sudah menghapus cache jadwal setelah akses ditolak.
            Result.success()
        } catch (exception: Exception) {
            if (app.authRepository.sessionState.value != session) {
                return Result.success()
            }

            Log.w("PatientAlarm", "Patient schedule sync failed.", exception)

            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }
}

object PatientAlarmWork {

    fun enqueue(context: Context) =
        WorkManager.getInstance(context).enqueueUniqueWork(
            "patient-alarm-reconcile",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<PatientAlarmWorker>().build()
        )

    fun periodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<PatientAlarmWorker>(
            6,
            TimeUnit.HOURS
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "patient-alarm-periodic",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun periodicSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<PatientScheduleSyncWorker>(
            15,
            TimeUnit.MINUTES
        ).setConstraints(constraints).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "patient-alarm-server-sync",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    // sinkron jadwal sekarang
    fun syncNow(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "patient-alarm-quick-sync",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<PatientScheduleSyncWorker>()
                .setConstraints(constraints)
                .build()
        )
    }

    // alarm sinkron tiap menit
    @SuppressLint("ScheduleExactAlarm")
    fun syncTicker(context: Context) {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            appContext,
            1,
            Intent(appContext, PatientSyncReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val at = System.currentTimeMillis() + 60_000L

        try {
            if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }
}

// pemicu sinkron jadwal
class PatientSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PatientAlarmWork.syncNow(context)
    }
}

class PatientAlarmRestoreReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in actions) return

        val result = goAsync()
        val appContext = context.applicationContext

        scope.launch {
            try {
                PatientAlarmWork.enqueue(appContext)
                    .result
                    .get(5, TimeUnit.SECONDS)
            } catch (exception: Exception) {
                Log.e("PatientAlarm", "Cannot enqueue restoration.", exception)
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