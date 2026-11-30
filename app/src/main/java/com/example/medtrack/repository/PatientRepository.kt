package com.example.medtrack.repository

import com.example.medtrack.model.Patient
import kotlinx.coroutines.flow.Flow

interface PatientRepository {

    fun observePatients(): Flow<List<Patient>>

    suspend fun getPatient(patientId: String): Patient?

    suspend fun addPatient(
        name: String,
        emergencyContactName: String? = null,
        age: Int,
        emergencyContact: String? = null,
        gender: String = "Not specified",
        medicalNotes: String = ""
    ): Patient

    suspend fun updatePatient(
        patientId: String,
        emergencyContactName: String? = null,
        name: String,
        age: Int,
        emergencyContact: String? = null,
        gender: String = "Not specified",
        medicalNotes: String = ""
    )

    suspend fun deletePatient(patientId: String)

    // Menyimpan id pasien versi backend setelah pasien dibuat di backend.
    suspend fun attachBackendId(patientId: String, backendId: String)
}