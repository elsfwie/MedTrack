package com.example.medtrack.repository

import java.time.LocalTime

class ManagedMedicationRepository {
    suspend fun create(
        patientId: String,
        name: String,
        dose: String,
        time: String
    ) {
        require(patientId.isNotBlank()) { "Pilih pasien terlebih dahulu." }

        check(!BackendApi.useDummy && !BackendApi.token.isNullOrBlank()) {
            "Masuk sebagai caregiver online untuk menambah jadwal pasien."
        }

        val cleanName = name.trim()
        val cleanDose = dose.trim()
        val cleanTime = time.trim()

        require(cleanName.isNotBlank()) { "Nama obat wajib diisi." }
        require(cleanDose.isNotBlank()) { "Dosis wajib diisi." }
        require(
            Regex("(?:[01]\\d|2[0-3]):[0-5]\\d").matches(cleanTime)
        ) {
            "Masukkan jam dengan format HH:mm, misalnya 08:30."
        }

        BackendApi.createMedication(
            patientId = patientId,
            name = cleanName,
            dosage = cleanDose,
            time = LocalTime.parse(cleanTime).toString()
        )
    }
}