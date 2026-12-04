package com.example.medtrack.di

import android.content.Context
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendPatientRepository
import com.example.medtrack.repository.BackendSharingRepository
import com.example.medtrack.repository.FakeAuthRepository
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.repository.LocalPatientRepository
import com.example.medtrack.repository.LocalPatientScheduleRepository
import com.example.medtrack.repository.LocalReminderRepository
import com.example.medtrack.repository.PatientAlarmScheduleRepository
import com.example.medtrack.repository.PatientAuthApi
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.repository.PatientScheduleRepository
import com.example.medtrack.repository.ReminderRepository
import com.example.medtrack.repository.SessionStore
import com.example.medtrack.repository.SharingRepository
import com.example.medtrack.repository.local.MedTrackDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    @Provides
    @Singleton
    fun provideSessionStore(
        @ApplicationContext context: Context
    ): SessionStore = SessionStore(context)

    @Provides
    @Singleton
    fun provideAuthRepository(
        sessionStore: SessionStore,
        @ApplicationCoroutineScope scope: CoroutineScope
    ): AuthRepository {
        return FakeAuthRepository(
            sessionStore = sessionStore,
            applicationScope = scope
        )
    }

    @Provides
    @Singleton
    fun provideLocalDataRepository(
        database: MedTrackDatabase
    ): LocalDataRepository = LocalDataRepository(database)

    @Provides
    @Singleton
    @LocalPatientSource
    fun provideLocalPatientRepository(
        database: MedTrackDatabase,
        authRepository: AuthRepository
    ): PatientRepository {
        return LocalPatientRepository(
            database = database,
            currentUser = authRepository.currentUser
        )
    }

    @Provides
    @Singleton
    fun providePatientRepository(
        @LocalPatientSource localRepository: PatientRepository
    ): PatientRepository {
        return BackendPatientRepository(fallback = localRepository)
    }

    @Provides
    @Singleton
    fun provideSharingRepository(): SharingRepository {
        return BackendSharingRepository()
    }

    @Provides
    @Singleton
    fun providePatientScheduleRepository(
        database: MedTrackDatabase,
        authRepository: AuthRepository
    ): PatientScheduleRepository =
        LocalPatientScheduleRepository(
            db = database,
            users = authRepository.currentUser
        )

    @Provides
    @Singleton
    fun provideReminderRepository(
        database: MedTrackDatabase,
        authRepository: AuthRepository
    ): ReminderRepository =
        LocalReminderRepository(
            database = database,
            currentUser = authRepository.currentUser
        )

    @Provides
    @Singleton
    @PatientDeviceIdentifier
    fun providePatientDeviceIdentifier(
        @ApplicationContext context: Context
    ): String {
        val preferences =
            context.getSharedPreferences("patient_device", Context.MODE_PRIVATE)

        return preferences.getString("device_id", null)
            ?: UUID.randomUUID().toString().also { id ->
                preferences.edit().putString("device_id", id).apply()
            }
    }

    @Provides
    @Singleton
    fun providePatientAlarmScheduleRepository(
        database: MedTrackDatabase,
        authRepository: AuthRepository,
        @PatientDeviceIdentifier deviceId: String
    ): PatientAlarmScheduleRepository =
        PatientAlarmScheduleRepository(
            db = database,
            users = authRepository.currentUser,
            fetch = { patientId ->
                PatientAuthApi.getMyMedications(
                    patientId = patientId,
                    deviceId = deviceId
                )
            }
        )
}