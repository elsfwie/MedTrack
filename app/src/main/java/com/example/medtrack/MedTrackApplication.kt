package com.example.medtrack

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.example.medtrack.alarm.PatientAlarmCoordinator
import com.example.medtrack.alarm.PatientAlarmNotification
import com.example.medtrack.alarm.PatientAlarmScheduler
import com.example.medtrack.alarm.PatientAlarmWork
import com.example.medtrack.di.ApplicationCoroutineScope
import com.example.medtrack.di.PatientDeviceIdentifier
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserProfile
import com.example.medtrack.reminder.platform.AndroidReminderScheduler
import com.example.medtrack.reminder.platform.ReminderEngine
import com.example.medtrack.reminder.platform.ReminderNotifications
import com.example.medtrack.reminder.platform.ReminderWork
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.DummyDataInitializer
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.repository.PatientAlarmScheduleRepository
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.repository.PatientScheduleRepository
import com.example.medtrack.repository.ReminderRepository
import com.example.medtrack.repository.SharingRepository
import com.example.medtrack.repository.local.MedTrackDatabase
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MedTrackApplication : Application() {

    @Inject
    @ApplicationCoroutineScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var database: MedTrackDatabase

    @Inject
    lateinit var localDataRepository: LocalDataRepository

    @Inject
    lateinit var patientRepository: PatientRepository

    @Inject
    lateinit var sharingRepository: SharingRepository

    @Inject
    @PatientDeviceIdentifier
    lateinit var patientDeviceId: String

    @Inject
    lateinit var patientAlarmSchedules: PatientAlarmScheduleRepository

    @Inject
    lateinit var reminderRepository: ReminderRepository

    @Inject
    lateinit var reminderScheduler: AndroidReminderScheduler

    @Inject
    lateinit var reminderNotifications: ReminderNotifications

    @Inject
    lateinit var reminderEngine: ReminderEngine

    @Inject
    lateinit var patientScheduleRepository: PatientScheduleRepository

    @Inject
    lateinit var patientAlarmScheduler: PatientAlarmScheduler

    @Inject
    lateinit var patientAlarmCoordinator: PatientAlarmCoordinator

    private val visible = MutableStateFlow(false)

    val appVisible = visible.asStateFlow()

    override fun onCreate() {
        super.onCreate()

        // Indikator online/offline di header butuh status backend real-time.
        BackendApi.startHeartbeat(applicationScope)
        startReminderPlatform()

        if (BuildConfig.DEBUG) {
            val initializer = DummyDataInitializer(
                database = database,
                preferences = getSharedPreferences(
                    "dummy_data",
                    MODE_PRIVATE
                )
            )

            applicationScope.launch {
                authRepository.currentUser.collect { user ->
                    if (user != null) {
                        try {
                            initializer.initialize(user)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            Log.e(
                                "DummyData",
                                "Pengisian data dummy gagal.",
                                exception
                            )
                        }
                    }
                }
            }
        }

        PatientAlarmNotification.createChannel(this)
        PatientAlarmWork.periodic(this)
        PatientAlarmWork.periodicSync(this)

        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                private val resumed =
                    mutableSetOf<Activity>()

                override fun onActivityResumed(
                    activity: Activity
                ) {
                    resumed += activity
                    visible.value = resumed.isNotEmpty()
                }

                override fun onActivityPaused(
                    activity: Activity
                ) {
                    resumed -= activity
                    visible.value = resumed.isNotEmpty()
                }

                override fun onActivityDestroyed(
                    activity: Activity
                ) {
                    resumed -= activity
                    visible.value = resumed.isNotEmpty()
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?
                ) = Unit

                override fun onActivityStarted(
                    activity: Activity
                ) = Unit

                override fun onActivityStopped(
                    activity: Activity
                ) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle
                ) = Unit
            }
        )

        applicationScope.launch {
            authRepository.currentUser
                .onEach { user ->
                    if (user != null) {
                        database.medTrackDao().insertProfile(
                            UserProfile(
                                id = user.id,
                                name = user.name
                                    ?: user.email.orEmpty(),
                                email = user.email.orEmpty(),
                                role = user.role.name
                            )
                        )
                    }
                }
                .retryWhen { error, _ ->
                    if (error is CancellationException) {
                        false
                    } else {
                        android.util.Log.e(
                            "PatientAlarm",
                            "Cannot synchronize local profile.",
                            error
                        )
                        delay(2_000)
                        true
                    }
                }
                .collect()
        }

        applicationScope.launch {
            combine(
                authRepository.sessionState,
                database.integrationDao()
                    .observeAllSchedules()
            ) { session, _ ->
                session
            }
                .filter {
                    it !is AuthSession.Checking
                }
                .onEach {
                    patientAlarmCoordinator.reconcile()
                    // mulai sinkron tiap menit
                    PatientAlarmWork.syncTicker(this@MedTrackApplication)
                }
                .retryWhen { error, _ ->
                    if (error is CancellationException) {
                        false
                    } else {
                        android.util.Log.e(
                            "PatientAlarm",
                            "Alarm reconciliation failed.",
                            error
                        )
                        delay(2_000)
                        true
                    }
                }
                .collect()
        }
    }

    private fun startReminderPlatform() {
        reminderNotifications.createChannel()
        ReminderWork.ensurePeriodic(this)

        applicationScope.launch {
            combine(
                authRepository.sessionState,
                reminderRepository.observeReminders()
            ) { session, _ ->
                session
            }
                .filter { session ->
                    session !is AuthSession.Checking
                }
                .onEach {
                    reminderEngine.reconcile()
                }
                .retryWhen { cause, _ ->
                    if (cause is CancellationException) {
                        false
                    } else {
                        Log.e(
                            "MedTrackReminder",
                            "Reminder observation failed.",
                            cause
                        )
                        delay(2_000L)
                        true
                    }
                }
                .collect()
        }
    }
}