package com.example.medtrack.di

import android.content.Context
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendPatientRepository
import com.example.medtrack.repository.BackendSharingRepository
import com.example.medtrack.repository.FakeAuthRepository
import com.example.medtrack.repository.FakeSharingRepository
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.repository.LocalPatientRepository
import com.example.medtrack.repository.PatientRepository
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
        return BackendSharingRepository(
            fallback = FakeSharingRepository()
        )
    }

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
}