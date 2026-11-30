package com.example.medtrack

import com.example.medtrack.alarm.OccurrencePlanner
import com.example.medtrack.model.PatientSchedule
import com.example.medtrack.model.PatientScheduleDraft
import com.example.medtrack.model.ScheduleRules
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PatientScheduleRulesTest {

    private fun draft() = PatientScheduleDraft(
        medicineName = " Obat contoh ",
        dose = " Dosis contoh ",
        dosageForm = "Tablet",
        days = setOf(1, 3, 5),
        frequency = 2,
        reminderTimes = listOf("20:00", "08:00")
    )

    private fun schedule() = PatientSchedule(
        id = "s1",
        patientId = "p1",
        revision = "r1",
        medicineName = "Obat contoh",
        dose = "Dosis contoh",
        dosageForm = "Tablet",
        days = (1..7).toSet(),
        frequency = 2,
        reminderTimes = listOf("08:00", "20:00")
    )

    @Test
    fun trimsAndSortsInput() {
        val result =
            ScheduleRules.normalize(draft())

        assertEquals(
            "Obat contoh",
            result.medicineName
        )

        assertEquals(
            listOf("08:00", "20:00"),
            result.reminderTimes
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankMedicine() {
        ScheduleRules.normalize(
            draft().copy(medicineName = " ")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongFrequency() {
        ScheduleRules.normalize(
            draft().copy(frequency = 3)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateTimes() {
        ScheduleRules.normalize(
            draft().copy(
                reminderTimes = listOf(
                    "08:00",
                    "08:00"
                )
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidDay() {
        ScheduleRules.normalize(
            draft().copy(days = setOf(0))
        )
    }

    @Test
    fun rejectsInvalidTime() {
        assertTrue(
            runCatching {
                ScheduleRules.normalize(
                    draft().copy(
                        reminderTimes = listOf(
                            "25:00",
                            "20:00"
                        )
                    )
                )
            }.isFailure
        )
    }

    @Test
    fun everyOccurrenceHasUniqueIdentity() {
        val result = OccurrencePlanner.expand(
            schedule(),
            Instant.parse("2030-01-01T00:00:00Z"),
            ZoneId.of("Asia/Jakarta")
        )

        assertTrue(result.isNotEmpty())

        assertEquals(
            result.size,
            result.map { it.id }.distinct().size
        )
    }

    @Test
    fun excludesPastOccurrences() {
        val now =
            Instant.parse("2030-01-01T02:00:00Z")

        val result = OccurrencePlanner.expand(
            schedule(),
            now,
            ZoneId.of("Asia/Jakarta")
        )

        assertTrue(
            result.all {
                it.triggerAtMillis > now.toEpochMilli()
            }
        )
    }

    @Test
    fun disabledScheduleProducesNoAlarm() {
        val result = OccurrencePlanner.expand(
            schedule().copy(enabled = false),
            Instant.parse("2030-01-01T00:00:00Z"),
            ZoneId.of("Asia/Jakarta")
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun editingRevisionChangesAlarmIdentity() {
        val now =
            Instant.parse("2030-01-01T00:00:00Z")

        val zone =
            ZoneId.of("Asia/Jakarta")

        val oldIds = OccurrencePlanner.expand(
            schedule(),
            now,
            zone
        ).map {
            it.id
        }.toSet()

        val newIds = OccurrencePlanner.expand(
            schedule().copy(revision = "r2"),
            now,
            zone
        ).map {
            it.id
        }.toSet()

        assertTrue(
            oldIds.intersect(newIds).isEmpty()
        )
    }
}