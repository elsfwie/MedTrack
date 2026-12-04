package com.example.medtrack.di

import android.content.Context
import com.example.medtrack.alarm.PatientAlarmCoordinator
import com.example.medtrack.alarm.PatientAlarmScheduler
import com.example.medtrack.reminder.platform.AndroidReminderScheduler
import com.example.medtrack.reminder.platform.FileReminderStateStore
import com.example.medtrack.reminder.platform.ReminderEngine
import com.example.medtrack.reminder.platform.ReminderNotifications
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.ReminderRepository
import com.example.medtrack.repository.local.MedTrackDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlatformModule {

    @Provides
    @Singleton
    fun provideReminderScheduler(
        @ApplicationContext context: Context
    ): AndroidReminderScheduler = AndroidReminderScheduler(context)

    @Provides
    @Singleton
    fun provideReminderNotifications(
        @ApplicationContext context: Context
    ): ReminderNotifications = ReminderNotifications(context)

    @Provides
    @Singleton
    fun provideReminderStateStore(
        @ApplicationContext context: Context
    ): FileReminderStateStore = FileReminderStateStore(context)

    @Provides
    @Singleton
    fun provideReminderEngine(
        authRepository: AuthRepository,
        reminderRepository: ReminderRepository,
        scheduler: AndroidReminderScheduler,
        notifications: ReminderNotifications,
        store: FileReminderStateStore
    ): ReminderEngine = ReminderEngine(
        sessions = authRepository.sessionState,
        repository = reminderRepository,
        alarms = scheduler,
        notifications = notifications,
        store = store
    )

    @Provides
    @Singleton
    fun providePatientAlarmScheduler(
        @ApplicationContext context: Context
    ): PatientAlarmScheduler = PatientAlarmScheduler(context)

    @Provides
    @Singleton
    fun providePatientAlarmCoordinator(
        @ApplicationContext context: Context,
        database: MedTrackDatabase,
        authRepository: AuthRepository,
        scheduler: PatientAlarmScheduler
    ): PatientAlarmCoordinator = PatientAlarmCoordinator(
        context = context,
        db = database,
        auth = authRepository,
        scheduler = scheduler
    )
}
