package com.example.medtrack.repository

import com.example.medtrack.model.PatientSchedule
import com.example.medtrack.model.PatientScheduleDraft
import kotlinx.coroutines.flow.Flow

interface PatientScheduleRepository {
    fun observeSchedules(
        patientId: String
    ): Flow<List<PatientSchedule>>

    suspend fun create(
        patientId: String,
        draft: PatientScheduleDraft
    ): PatientSchedule

    suspend fun update(
        scheduleId: String,
        draft: PatientScheduleDraft
    )

    suspend fun delete(
        scheduleId: String
    )
}