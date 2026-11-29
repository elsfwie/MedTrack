package com.example.medtrack.alarm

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
import androidx.core.app.ServiceCompat
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class PatientAlarmService : Service() {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate
    )

    private var player: MediaPlayer? = null
    private var observing = false

    private val app: MedTrackApplication
        get() = application as MedTrackApplication

    override fun onBind(
        intent: Intent?
    ): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        val id = intent?.getStringExtra(
            PatientAlarmScheduler.EXTRA_ID
        )

        if (id.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        try {
            ServiceCompat.startForeground(
                this,
                PatientAlarmNotification.ID,
                PatientAlarmNotification.build(this),
                if (Build.VERSION.SDK_INT >= 29) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
            )
        } catch (exception: Exception) {
            Log.e(
                "PatientAlarm",
                "Foreground start failed.",
                exception
            )

            stopSelf(startId)
            return START_NOT_STICKY
        }

        scope.launch {
            try {
                val claimed =
                    app.patientAlarmCoordinator.claim(id)

                if (claimed && !observing) {
                    observing = true
                    observeActiveAlarms()
                } else if (!claimed && !observing) {
                    stopSelfResult(startId)
                }

                PatientAlarmWork.enqueue(
                    this@PatientAlarmService
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e(
                    "PatientAlarm",
                    "Alarm validation failed.",
                    exception
                )

                if (!observing) {
                    stopSelfResult(startId)
                }
            }
        }

        return START_NOT_STICKY
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeActiveAlarms() {
        scope.launch {
            try {
                app.authRepository.sessionState
                    .flatMapLatest { session ->
                        val user =
                            (session as? AuthSession.SignedIn)
                                ?.user

                        if (
                            user?.role != UserRole.PATIENT
                        ) {
                            flowOf(
                                Pair<String?, Boolean>(
                                    null,
                                    false
                                )
                            )
                        } else {
                            combine(
                                app.database
                                    .integrationDao()
                                    .observeRinging(user.id),
                                app.appVisible
                            ) { rows, visible ->
                                Pair(
                                    user.id,
                                    rows.isNotEmpty() &&
                                            !visible
                                )
                            }
                        }
                    }
                    .collect { (patientId, shouldRing) ->
                        if (!shouldRing) {
                            stopSound()

                            if (
                                patientId != null &&
                                app.appVisible.value
                            ) {
                                app.database
                                    .integrationDao()
                                    .markOpened(patientId)
                            }

                            stopForeground(
                                STOP_FOREGROUND_REMOVE
                            )

                            stopSelf()
                        } else {
                            startSound()
                        }
                    }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e(
                    "PatientAlarm",
                    "Alarm observation failed.",
                    exception
                )

                stopSound()
                stopSelf()
            }
        }
    }

    private fun startSound() {
        if (player != null) {
            return
        }

        val uri =
            RingtoneManager.getDefaultUri(
                RingtoneManager.TYPE_ALARM
            ) ?: RingtoneManager.getDefaultUri(
                RingtoneManager.TYPE_NOTIFICATION
            ) ?: return

        val created = MediaPlayer()
        player = created

        try {
            created.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(
                        AudioAttributes.CONTENT_TYPE_SONIFICATION
                    )
                    .build()
            )

            created.setWakeMode(
                this,
                PowerManager.PARTIAL_WAKE_LOCK
            )

            created.setDataSource(this, uri)
            created.isLooping = true

            created.setOnPreparedListener {
                if (player === it) {
                    it.start()
                }
            }

            created.setOnErrorListener { _, _, _ ->
                stopSound()
                true
            }

            created.prepareAsync()
        } catch (exception: Exception) {
            Log.e(
                "PatientAlarm",
                "Alarm audio failed.",
                exception
            )

            stopSound()
        }
    }

    private fun stopSound() {
        player?.release()
        player = null
    }

    override fun onDestroy() {
        stopSound()
        scope.cancel()
        super.onDestroy()
    }
}