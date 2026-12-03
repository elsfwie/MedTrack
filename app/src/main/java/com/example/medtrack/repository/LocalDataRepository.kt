package com.example.medtrack.repository

import androidx.room.withTransaction
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserProfile
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.local.MedTrackDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.LocalDate

class LocalDataRepository(
    private val database: MedTrackDatabase
) {
    private val dao = database.medTrackDao()

    private suspend fun ensureInitialData(user: AuthUser) {
        database.withTransaction {
            val initialName = when {
                !user.name.isNullOrBlank() -> user.name.orEmpty()
                user.role == UserRole.PATIENT -> "Jessica Jane"
                user.id == "demo_acc_caregiver" -> "John Doe"
                else -> user.email
                    ?.substringBefore("@")
                    ?.takeIf { it.isNotBlank() }
                    ?: "Caregiver"
            }

            dao.insertProfile(
                UserProfile(
                    id = user.id,
                    name = initialName,
                    email = user.email.orEmpty(),
                    role = user.role.name
                )
            )
        }
    }

    fun observeSchedules(
        user: AuthUser,
        date: LocalDate
    ): Flow<List<MedicationSchedule>> = flow {
        ensureInitialData(user)
        emitAll(dao.observeSchedules(user.id, date.toString()))
    }

    fun observeProfile(user: AuthUser): Flow<UserProfile?> = flow {
        ensureInitialData(user)
        emitAll(dao.observeProfile(user.id))
    }

    suspend fun updateCaregiverProfile(
        userId: String,
        name: String,
        email: String
    ) {
        check(dao.updateCaregiverProfile(userId, name, email) == 1) {
            "Caregiver profile was not found."
        }
    }

    suspend fun addSchedule(schedule: MedicationSchedule) {
        dao.insertSchedule(schedule)
    }

    suspend fun updateSchedule(schedule: MedicationSchedule) {
        check(
            dao.updateSchedule(
                ownerId = schedule.ownerId,
                id = schedule.id,
                date = schedule.date,
                medicineName = schedule.medicineName,
                dose = schedule.dose,
                time = schedule.time,
                status = schedule.status
            ) == 1
        ) {
            "Schedule was not found."
        }
    }

    suspend fun deleteSchedule(schedule: MedicationSchedule) {
        check(dao.deleteSchedule(schedule.ownerId, schedule.id) == 1) {
            "Schedule was not found."
        }
    }

    suspend fun syncCaregiverReminders(
        user: AuthUser,
        desiredSchedules: List<MedicationSchedule>
    ) {
        if (user.role != UserRole.CAREGIVER) return
        database.withTransaction {
            ensureInitialData(user)
            val existing = dao.getCaregiverReminderSchedules(user.id)
            val existingById = existing.associateBy { it.id }
            val desiredById = desiredSchedules.associateBy { it.id }

            val toDelete = (existingById.keys - desiredById.keys).toList()
            if (toDelete.isNotEmpty()) {
                dao.deleteSchedulesByIds(user.id, toDelete)
            }

            val toUpsert = desiredSchedules.filter { existingById[it.id] != it }
            if (toUpsert.isNotEmpty()) {
                dao.upsertSchedules(toUpsert)
            }
        }
    }

    suspend fun upsertCaregiverReminders(
        user: AuthUser,
        schedules: List<MedicationSchedule>
    ) {
        if (user.role != UserRole.CAREGIVER || schedules.isEmpty()) return
        database.withTransaction {
            ensureInitialData(user)
            dao.upsertSchedules(schedules)
        }
    }
}