package com.example.medtrack.repository

import javax.inject.Inject

class ManagedMedicationRepository @Inject constructor(){

    suspend fun create(
        patientId: String,
        name: String,
        dose: String,
        time: String
    ) {
        val cleanPatientId = patientId.trim()
        val cleanName = name.trim()
        val cleanDose = dose.trim()
        val cleanTime = time.trim()

        require(cleanPatientId.isNotEmpty()) {
            "Pilih pasien terlebih dahulu."
        }

        require(cleanName.isNotEmpty()) {
            "Nama obat wajib diisi."
        }

        require(cleanDose.isNotEmpty()) {
            "Dosis wajib diisi."
        }

        require(TIME_PATTERN.matches(cleanTime)) {
            "Masukkan jam dengan format HH:mm, misalnya 08:30."
        }

        check(!BackendApi.useDummy && !BackendApi.token.isNullOrBlank()) {
            "Masuk sebagai caregiver online untuk menyimpan jadwal."
        }

        BackendApi.createMedication(
            patientId = cleanPatientId,
            name = cleanName,
            dosage = cleanDose,
            time = cleanTime
        )
    }

    private companion object {
        val TIME_PATTERN = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
    }
}