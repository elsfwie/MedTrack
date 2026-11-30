package com.example.medtrack.repository.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.medtrack.model.PatientSchedule

@Entity(
    tableName = "caregiver_connections",
    indices = [
        Index(
            value = ["pairKey"],
            unique = true
        )
    ]
)
data class ConnectionEntity(
    @PrimaryKey
    val id: String,
    val pairKey: String,
    val fromId: String,
    val toId: String,
    val status: String
)

@Entity(
    tableName = "patient_shares",
    primaryKeys = ["patientId", "caregiverId"],
    foreignKeys = [
        ForeignKey(
            entity = PatientEntity::class,
            parentColumns = ["id"],
            childColumns = ["patientId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ConnectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["connectionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("connectionId")
    ]
)
data class PatientShareEntity(
    val patientId: String,
    val caregiverId: String,
    val connectionId: String
)

@Entity(
    tableName = "patient_schedules",
    foreignKeys = [
        ForeignKey(
            entity = PatientEntity::class,
            parentColumns = ["id"],
            childColumns = ["patientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("patientId")
    ]
)
data class PatientScheduleEntity(
    @PrimaryKey
    val id: String,
    val patientId: String,
    val revision: String,
    val medicineName: String,
    val dose: String,
    val dosageForm: String,
    val daysCsv: String,
    val frequency: Int,
    val timesCsv: String,
    val enabled: Boolean
)

@Entity(
    tableName = "alarm_occurrences",
    foreignKeys = [
        ForeignKey(
            entity = PatientScheduleEntity::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("scheduleId"),
        Index("patientId")
    ]
)
data class AlarmOccurrenceEntity(
    @PrimaryKey
    val id: String,
    val scheduleId: String,
    val patientId: String,
    val revision: String,
    val triggerAtMillis: Long,
    val state: String = "SCHEDULED"
)

fun PatientScheduleEntity.toModel() =
    PatientSchedule(
        id = id,
        patientId = patientId,
        revision = revision,
        medicineName = medicineName,
        dose = dose,
        dosageForm = dosageForm,
        days = daysCsv
            .split(",")
            .map(String::toInt)
            .toSet(),
        frequency = frequency,
        reminderTimes = timesCsv.split(","),
        enabled = enabled
    )