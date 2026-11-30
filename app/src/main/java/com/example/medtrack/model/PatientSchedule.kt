package com.example.medtrack.model

import java.time.LocalTime

data class PatientScheduleDraft(
    val medicineName: String,
    val dose: String,
    val dosageForm: String,
    val days: Set<Int>,
    val frequency: Int,
    val reminderTimes: List<String>
)

data class PatientSchedule(
    val id: String,
    val patientId: String,
    val revision: String,
    val medicineName: String,
    val dose: String,
    val dosageForm: String,
    val days: Set<Int>,
    val frequency: Int,
    val reminderTimes: List<String>,
    val enabled: Boolean = true
)

object ScheduleRules {
    fun normalize(
        input: PatientScheduleDraft
    ): PatientScheduleDraft {
        require(input.medicineName.isNotBlank()) {
            "Nama obat wajib diisi."
        }

        require(input.dose.isNotBlank()) {
            "Dosis wajib diisi."
        }

        require(input.dosageForm.isNotBlank()) {
            "Bentuk obat wajib diisi."
        }

        require(
            input.days.isNotEmpty() &&
                    input.days.all { it in 1..7 }
        ) {
            "Pilih hari 1–7: Senin sampai Minggu."
        }

        require(input.frequency in 1..24) {
            "Frekuensi harus antara 1 dan 24."
        }

        require(
            input.reminderTimes.size == input.frequency
        ) {
            "Jumlah waktu harus sama dengan frekuensi."
        }

        val times = input.reminderTimes.map { value ->
            val clean = value.trim()

            require(
                Regex("\\d{2}:\\d{2}").matches(clean)
            ) {
                "Format waktu harus HH:mm."
            }

            LocalTime.parse(clean).toString()
        }

        require(times.distinct().size == times.size) {
            "Waktu pengingat tidak boleh duplikat."
        }

        return input.copy(
            medicineName = input.medicineName.trim(),
            dose = input.dose.trim(),
            dosageForm = input.dosageForm.trim(),
            days = input.days.toSortedSet(),
            reminderTimes = times.sorted()
        )
    }
}