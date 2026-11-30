package com.example.medtrack

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.BackendPatientRepository
import com.example.medtrack.repository.BackendSharingRepository
import android.provider.Settings
import android.util.Log
import androidx.room.Room
import com.example.medtrack.alarm.PatientAlarmCoordinator
import com.example.medtrack.alarm.PatientAlarmNotification
import com.example.medtrack.alarm.PatientAlarmScheduler
import com.example.medtrack.alarm.PatientAlarmWork
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserProfile
import com.example.medtrack.model.UserRole
import com.example.medtrack.reminder.platform.AndroidReminderScheduler
import com.example.medtrack.reminder.platform.FileReminderStateStore
import com.example.medtrack.reminder.platform.ReminderEngine
import com.example.medtrack.reminder.platform.ReminderNotifications
import com.example.medtrack.reminder.platform.ReminderWork
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.DummyDataInitializer
import com.example.medtrack.repository.FakeAuthRepository
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.repository.LocalPatientRepository
import com.example.medtrack.repository.LocalPatientScheduleRepository
import com.example.medtrack.repository.LocalReminderRepository
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.repository.PatientScheduleRepository
import com.example.medtrack.repository.ReminderRepository
import com.example.medtrack.repository.SessionStore
import com.example.medtrack.repository.SharingRepository
import com.example.medtrack.repository.local.DatabaseMigrations
import com.example.medtrack.repository.local.IntegrationMigrations
import com.example.medtrack.repository.local.MedTrackDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

class MedTrackApplication : Application() {

    private val applicationScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val authRepository: AuthRepository by lazy {
        FakeAuthRepository(
            sessionStore = SessionStore(this),
            applicationScope = applicationScope
        )
    }

    internal val database: MedTrackDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            MedTrackDatabase::class.java,
            "medtrack.db"
        )
            .addMigrations(
                DatabaseMigrations.MIGRATION_1_2,
                DatabaseMigrations.MIGRATION_2_3,
                DatabaseMigrations.MIGRATION_3_4,
                IntegrationMigrations.FROM_4
            )
            .build()
    }

    val localDataRepository: LocalDataRepository by lazy {
        LocalDataRepository(database)
    }

    val patientRepository: PatientRepository by lazy {
        // Backend asli dulu (Supabase); backend mati -> fallback ke data lokal.
        val local = LocalPatientRepository(
            database = database,
            currentUser = authRepository.currentUser
        )
        BackendPatientRepository(fallback = local)
    }

    val sharingRepository: SharingRepository by lazy {
        // Backend asli dulu; backend mati -> fallback ke data dummy (popup offline).
        BackendSharingRepository()
    }

    val patientDeviceId: String by lazy {
        // ANDROID_ID bisa berubah (wipe/update); identitas perangkat pasien
        // pakai UUID yang disimpan sekali dan dipakai terus.
        val prefs = getSharedPreferences("patient_device", MODE_PRIVATE)
        prefs.getString("device_id", null)
            ?: java.util.UUID.randomUUID().toString().also { id ->
                prefs.edit().putString("device_id", id).apply()
            }
    }



    // Jembatan: jadwal obat dari backend ditulis ke penyimpanan lokal Hana,
    // supaya alarm engine (LocalPatientScheduleRepository/Worker) melihatnya.
    // Hanya upsert; jadwal yang dihapus di backend tetap berbunyi sampai dihapus manual.
    suspend fun syncAlarmSchedules(
        patientId: String,
        patientName: String,
        backendMeds: List<com.example.medtrack.model.MedicationSchedule>
    ) {
        val dao = database.integrationDao()

        // patient_schedules punya foreign key ke patients; pasien dari backend
        // belum ada di tabel lokal, jadi buat baris induknya dulu.
        if (database.patientDao().getPatient(patientId, patientId) == null) {
            database.patientDao().insertPatient(
                com.example.medtrack.repository.local.PatientEntity(
                    id = patientId,
                    createdBy = patientId,
                    name = patientName,
                    age = 0,
                    emergencyContact = null
                )
            )
        }

        val existing = dao.observeSchedules(patientId).first().associateBy { it.id }

        for (med in backendMeds) {
            val time = med.time.split(":").take(2).joinToString(":")
            val local = existing[med.id]
            val content = listOf(med.medicineName, med.dose, time).joinToString("|")
            val unchanged = local != null && listOf(
                local.medicineName,
                local.dose,
                local.timesCsv
            ).joinToString("|") == content

            if (unchanged) continue

            val entity = com.example.medtrack.repository.local.PatientScheduleEntity(
                id = med.id,
                patientId = patientId,
                revision = java.util.UUID.randomUUID().toString(),
                medicineName = med.medicineName,
                dose = med.dose,
                dosageForm = "",
                daysCsv = "1,2,3,4,5,6,7",
                frequency = 1,
                timesCsv = time,
                enabled = true
            )

            if (local == null) dao.insertSchedule(entity) else dao.updateSchedule(entity)
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Pastikan identitas perangkat pasien sudah ada sejak start.
        patientDeviceId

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

        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                private val resumed =
                    mutableSetOf<Activity>()

                override fun onActivityResumed(
                    activity: Activity
                ) {
                    resumed += activity
                    visible.value = resumed.isNotEmpty()

                    applicationScope.launch {
                        try {
                            val user =
                                authRepository.currentUser.value

                            if (
                                user?.role == UserRole.PATIENT
                            ) {
                                database.integrationDao()
                                    .markOpened(user.id)
                            }
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            android.util.Log.e(
                                "PatientAlarm",
                                "Cannot record opened alarm.",
                                exception
                            )
                        }
                    }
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

    val reminderRepository: ReminderRepository by lazy {
        LocalReminderRepository(
            database = database,
            currentUser = authRepository.currentUser
        )
    }

    val reminderScheduler: AndroidReminderScheduler by lazy {
        AndroidReminderScheduler(this)
    }

    val reminderNotifications: ReminderNotifications by lazy {
        ReminderNotifications(this)
    }

    private val reminderStateStore by lazy {
        FileReminderStateStore(this)
    }

    val reminderEngine: ReminderEngine by lazy {
        ReminderEngine(
            sessions = authRepository.sessionState,
            repository = reminderRepository,
            alarms = reminderScheduler,
            notifications = reminderNotifications,
            store = reminderStateStore
        )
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

    val patientScheduleRepository: PatientScheduleRepository by lazy {
        LocalPatientScheduleRepository(
            database,
            authRepository.currentUser
        )
    }

    private val visible =
        MutableStateFlow(false)

    val appVisible =
        visible.asStateFlow()

    val patientAlarmScheduler by lazy {
        PatientAlarmScheduler(this)
    }

    val patientAlarmCoordinator by lazy {
        PatientAlarmCoordinator(
            context = this,
            db = database,
            auth = authRepository,
            scheduler = patientAlarmScheduler
        )
    }
}