package com.example.medtrack.repository

import androidx.room.withTransaction
import com.example.medtrack.alarm.OccurrencePlanner
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserProfile
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.local.AlarmOccurrenceEntity
import com.example.medtrack.repository.local.MedTrackDatabase
import com.example.medtrack.repository.local.PatientEntity
import com.example.medtrack.repository.local.PatientScheduleEntity
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PatientAlarmScheduleRepository(
    private val db: MedTrackDatabase,
    private val users: StateFlow<AuthUser?>,
    private val fetch: suspend (String) -> List<MedicationSchedule>
) {
    private val dao = db.integrationDao()
    private val mutex = Mutex()

    suspend fun refresh(user: AuthUser): List<MedicationSchedule> =
        mutex.withLock {
            check(user.role == UserRole.PATIENT && users.value == user) {
                "Sesi pasien tidak aktif."
            }

            val medications = try {
                fetch(user.id)
            } catch (exception: PatientMedicationAccessDenied) {
                replaceSnapshot(user, emptyList())
                throw exception
            }

            replaceSnapshot(user, medications)
            medications
        }

    private suspend fun replaceSnapshot(
        user: AuthUser,
        medications: List<MedicationSchedule>
    ) {
        require(medications.all { it.ownerId == user.id && it.id.isNotBlank() }) {
            "Data jadwal tidak cocok dengan pasien aktif."
        }

        require(medications.map { it.id }.distinct().size == medications.size) {
            "Data server berisi ID jadwal yang duplikat."
        }

        val timedMedications = medications
            .filter { it.time.isNotBlank() }
            .associateBy { it.id }

        require(timedMedications.values.all { TIME_PATTERN.matches(it.time) }) {
            "Data server berisi jam pengingat yang tidak valid."
        }

        db.withTransaction {
            check(users.value == user) { "Sesi pasien berubah." }

            val patient = dao.patient(user.id)

            // Baris pasien untuk cache alarm dimiliki oleh akun pasien itu sendiri.
            check(patient == null || patient.createdBy == user.id) {
                "ID pasien bentrok dengan data lokal caregiver."
            }

            if (patient == null && timedMedications.isNotEmpty()) {
                val patientName = user.name ?: "Patient"

                db.medTrackDao().insertProfile(
                    UserProfile(
                        id = user.id,
                        name = patientName,
                        email = user.email.orEmpty(),
                        role = UserRole.PATIENT.name
                    )
                )

                db.patientDao().insertPatient(
                    PatientEntity(
                        id = user.id,
                        createdBy = user.id,
                        name = patientName,
                        age = 0,
                        emergencyContact = null,
                        backendId = user.id
                    )
                )
            }

            val existing = dao.observeSchedules(user.id)
                .first()
                .associateBy { it.id }

            for ((id, medication) in timedMedications) {
                val previous = existing[id]
                val row = PatientScheduleEntity(
                    id = id,
                    patientId = user.id,
                    revision = previous?.revision ?: UUID.randomUUID().toString(),
                    medicineName = medication.medicineName,
                    dose = medication.dose,
                    dosageForm = "",
                    daysCsv = "1,2,3,4,5,6,7",
                    frequency = 1,
                    timesCsv = medication.time,
                    enabled = true
                )

                if (previous == null) {
                    dao.insertSchedule(row)
                } else if (previous != row) {
                    val updated = row.copy(
                        revision = UUID.randomUUID().toString()
                    )
                    check(dao.updateSchedule(updated) == 1) {
                        "Cache jadwal gagal diperbarui."
                    }
                }
            }

            for (removedId in existing.keys - timedMedications.keys) {
                dao.deleteSchedule(removedId)
            }

            val currentById = dao.observeSchedules(user.id)
                .first()
                .associateBy { it.id }

            val today = LocalDate.now().toString()
            val zone = ZoneId.systemDefault()
            val snoozePattern = "%|${OccurrencePlanner.SNOOZE_MARKER}|%"
            val todayPattern = "%|$today|%"
            for (medication in medications) {
                val normalizedStatus = medication.status.trim().lowercase()
                if (normalizedStatus in RESOLVED_STATUSES) {
                    val scheduleRow = currentById[medication.id]
                    if (scheduleRow != null && medication.time.isNotBlank()) {
                        val todayId = "${scheduleRow.id}|${scheduleRow.revision}|$today|${medication.time}"
                        val triggerMillis = OccurrencePlanner.triggerForId(todayId, zone)
                        if (triggerMillis != null) {
                            dao.insertOccurrences(
                                listOf(
                                    AlarmOccurrenceEntity(
                                        id = todayId,
                                        scheduleId = scheduleRow.id,
                                        patientId = user.id,
                                        revision = scheduleRow.revision,
                                        triggerAtMillis = triggerMillis,
                                        state = "OPENED"
                                    )
                                )
                            )
                        }
                    }
                    dao.resolveScheduleForToday(
                        patientId = user.id,
                        scheduleId = medication.id,
                        snoozePattern = snoozePattern,
                        todayPattern = todayPattern
                    )
                }
            }

            check(users.value == user) { "Sesi pasien berubah." }
        }
    }

    private companion object {
        val TIME_PATTERN = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
        val RESOLVED_STATUSES = setOf("taken", "done", "completed", "skipped", "not", "missed")
    }
}