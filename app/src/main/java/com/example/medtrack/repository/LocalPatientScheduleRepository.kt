package com.example.medtrack.repository

import androidx.room.withTransaction
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.PatientSchedule
import com.example.medtrack.model.PatientScheduleDraft
import com.example.medtrack.model.ScheduleRules
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.local.MedTrackDatabase
import com.example.medtrack.repository.local.PatientScheduleEntity
import com.example.medtrack.repository.local.toModel
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

class LocalPatientScheduleRepository(
    private val db: MedTrackDatabase,
    private val users: StateFlow<AuthUser?>
) : PatientScheduleRepository {

    private val dao = db.integrationDao()

    private suspend fun canRead(
        user: AuthUser,
        patientId: String
    ): Boolean {
        val patient =
            dao.patient(patientId) ?: return false

        return when (user.role) {
            UserRole.PATIENT ->
                user.id == patientId

            UserRole.CAREGIVER ->
                patient.createdBy == user.id ||
                        dao.hasShare(user.id, patientId)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSchedules(
        patientId: String
    ): Flow<List<PatientSchedule>> =
        users.flatMapLatest { user ->
            if (user == null) {
                flowOf(emptyList())
            } else {
                flow {
                    dao.observeSchedules(patientId)
                        .collect { rows ->
                            if (users.value != user) {
                                emit(emptyList())
                            } else {
                                val allowed =
                                    canRead(user, patientId)

                                emit(
                                    if (
                                        allowed &&
                                        users.value == user
                                    ) {
                                        rows.map {
                                            it.toModel()
                                        }
                                    } else {
                                        emptyList()
                                    }
                                )
                            }
                        }
                }
            }
        }

    private suspend fun requireOwner(
        user: AuthUser,
        patientId: String
    ) {
        check(user.role == UserRole.CAREGIVER) {
            "Hanya caregiver pemilik yang dapat mengubah jadwal."
        }

        check(
            dao.patient(patientId)?.createdBy == user.id
        ) {
            "Pasien bukan milik caregiver aktif."
        }
    }

    private suspend fun <T> write(
        block: suspend (AuthUser) -> T
    ): T {
        val user = checkNotNull(users.value) {
            "Silakan login."
        }

        return db.withTransaction {
            check(users.value == user)

            val result = block(user)

            check(users.value == user) {
                "Sesi berubah."
            }

            result
        }
    }

    override suspend fun create(
        patientId: String,
        draft: PatientScheduleDraft
    ): PatientSchedule =
        write { user ->
            requireOwner(user, patientId)

            val clean = ScheduleRules.normalize(draft)

            val entity = PatientScheduleEntity(
                id = UUID.randomUUID().toString(),
                patientId = patientId,
                revision = UUID.randomUUID().toString(),
                medicineName = clean.medicineName,
                dose = clean.dose,
                dosageForm = clean.dosageForm,
                daysCsv = clean.days.joinToString(","),
                frequency = clean.frequency,
                timesCsv = clean.reminderTimes.joinToString(","),
                enabled = true
            )

            dao.insertSchedule(entity)
            entity.toModel()
        }

    override suspend fun update(
        scheduleId: String,
        draft: PatientScheduleDraft
    ) {
        write { user ->
            val old =
                checkNotNull(dao.schedule(scheduleId)) {
                    "Jadwal tidak ditemukan."
                }

            requireOwner(user, old.patientId)

            val clean = ScheduleRules.normalize(draft)

            val updated = old.copy(
                revision = UUID.randomUUID().toString(),
                medicineName = clean.medicineName,
                dose = clean.dose,
                dosageForm = clean.dosageForm,
                daysCsv = clean.days.joinToString(","),
                frequency = clean.frequency,
                timesCsv = clean.reminderTimes.joinToString(",")
            )

            check(dao.updateSchedule(updated) == 1) {
                "Jadwal gagal diperbarui."
            }
        }
    }

    override suspend fun delete(
        scheduleId: String
    ) {
        write { user ->
            val old =
                checkNotNull(dao.schedule(scheduleId)) {
                    "Jadwal tidak ditemukan."
                }

            requireOwner(user, old.patientId)

            check(dao.deleteSchedule(scheduleId) == 1) {
                "Jadwal gagal dihapus."
            }
        }
    }
}