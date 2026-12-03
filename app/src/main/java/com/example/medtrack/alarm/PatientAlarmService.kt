package com.example.medtrack.alarm

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PatientAlarmService : Service() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate
    )

    private val claimedIds = MutableStateFlow<Set<String>>(emptySet())
    private var player: MediaPlayer? = null
    private var observing = false
    private var lastNotificationSignature: String? = null

    private val app: MedTrackApplication
        get() = application as MedTrackApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        val id = intent?.getStringExtra(PatientAlarmScheduler.EXTRA_ID)

        if (id.isNullOrBlank()) {
            if (!observing) stopSelf(startId)
            return START_NOT_STICKY
        }

        try {
            ServiceCompat.startForeground(
                this,
                PatientAlarmNotification.ID,
                PatientAlarmNotification.build(
                    context = this,
                    activeOccurrenceIds = claimedIds.value + id,
                    onlyAlertOnce = true
                ),
                if (Build.VERSION.SDK_INT >= 29) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
            )
        } catch (exception: Exception) {
            Log.e(TAG, "Foreground start failed.", exception)
            if (!observing) stopSelf(startId)
            return START_NOT_STICKY
        }

        scope.launch {
            try {
                val claimed = app.patientAlarmCoordinator.claim(id)

                if (claimed) {
                    claimedIds.value = claimedIds.value + id

                    if (!observing) {
                        observing = true
                        observeActiveAlarms()
                    }
                } else if (!observing) {
                    stopSelfResult(startId)
                }

                PatientAlarmWork.enqueue(this@PatientAlarmService)
            } catch (exception: TimeoutCancellationException) {
                Log.w(TAG, "Timed out waiting for the patient session.", exception)
                if (!observing) stopSelfResult(startId)
                PatientAlarmWork.enqueue(this@PatientAlarmService)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e(TAG, "Alarm validation failed.", exception)
                if (!observing) stopSelfResult(startId)
            }
        }

        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeActiveAlarms() {
        scope.launch {
            try {
                app.authRepository.sessionState
                    .flatMapLatest { session ->
                        val user = (session as? AuthSession.SignedIn)?.user

                        if (user?.role != UserRole.PATIENT) {
                            flowOf(AlarmState())
                        } else {
                            combine(
                                app.database.integrationDao().observeRinging(user.id),
                                claimedIds
                            ) { rows, activeIds ->
                                val activeRows = rows.filter { row -> row.id in activeIds }
                                AlarmState(
                                    patientId = user.id,
                                    activeIds = activeRows.map { it.id },
                                    scheduleIds = activeRows.map { it.scheduleId }.distinct(),
                                    shouldRing = activeRows.isNotEmpty()
                                )
                            }
                        }
                    }
                    .collect { state ->
                        if (state.shouldRing) {
                            startSound()
                            updateAlarmNotification(state.scheduleIds, state.activeIds)
                            return@collect
                        }

                        stopSound()
                        lastNotificationSignature = null
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e(TAG, "Alarm observation failed.", exception)
                stopSound()
                lastNotificationSignature = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun updateAlarmNotification(
        scheduleIds: List<String>,
        activeIds: List<String>
    ) {
        val label = withContext(Dispatchers.IO) {
            val dao = app.database.integrationDao()
            scheduleIds.mapNotNull { scheduleId ->
                dao.schedule(scheduleId)?.let { schedule ->
                    val name = schedule.medicineName.trim()
                    val dose = schedule.dose.trim()
                    when {
                        name.isNotEmpty() && dose.isNotEmpty() -> "$name $dose"
                        name.isNotEmpty() -> name
                        else -> null
                    }
                }
            }.joinToString(", ")
        }.takeIf { it.isNotBlank() }

        val signature = "${label.orEmpty()}|${activeIds.sorted().joinToString(",")}"
        if (signature == lastNotificationSignature) return
        lastNotificationSignature = signature

        val notification = PatientAlarmNotification.build(
            context = this,
            medicineLabel = label,
            activeOccurrenceIds = activeIds,
            onlyAlertOnce = false
        )

        try {
            NotificationManagerCompat.from(this).notify(
                PatientAlarmNotification.ID,
                notification
            )
        } catch (_: SecurityException) {
        }
    }

    private fun startSound() {
        if (player != null) return

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return

        val created = MediaPlayer()
        player = created

        try {
            created.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            created.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            created.setDataSource(this, uri)
            created.isLooping = true

            created.setOnPreparedListener { prepared ->
                if (player === prepared) {
                    try {
                        prepared.start()
                    } catch (exception: IllegalStateException) {
                        Log.e(TAG, "Cannot start alarm audio.", exception)
                        stopSound()
                    }
                }
            }

            created.setOnErrorListener { failed, what, extra ->
                Log.e(TAG, "Alarm audio error: $what/$extra.")
                if (player === failed) stopSound()
                true
            }

            created.prepareAsync()
        } catch (exception: Exception) {
            Log.e(TAG, "Alarm audio setup failed.", exception)
            stopSound()
        }
    }

    private fun stopSound() {
        val active = player
        player = null
        active?.release()
    }

    override fun onDestroy() {
        scope.cancel()
        stopSound()
        super.onDestroy()
    }

    private data class AlarmState(
        val patientId: String? = null,
        val activeIds: List<String> = emptyList(),
        val scheduleIds: List<String> = emptyList(),
        val shouldRing: Boolean = false
    )

    private companion object {
        const val TAG = "PatientAlarm"
    }
}
