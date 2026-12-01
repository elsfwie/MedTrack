package com.example.medtrack

import com.example.medtrack.alarm.OccurrencePlanner
import com.example.medtrack.model.PatientSchedule
import com.example.medtrack.model.PatientScheduleDraft
import com.example.medtrack.model.ScheduleRules
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatientScheduleRulesTest {

    private val now = Instant.parse("2030-01-01T00:00:00Z")
    private val jakarta = ZoneId.of("Asia/Jakarta")

    private fun draft() = PatientScheduleDraft(
        medicineName = " Obat contoh ",
        dose = " Dosis contoh ",
        dosageForm = " Tablet ",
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
        val result = ScheduleRules.normalize(draft())

        assertEquals("Obat contoh", result.medicineName)
        assertEquals("Dosis contoh", result.dose)
        assertEquals("Tablet", result.dosageForm)
        assertEquals(listOf("08:00", "20:00"), result.reminderTimes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankMedicine() {
        ScheduleRules.normalize(draft().copy(medicineName = " "))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongFrequency() {
        ScheduleRules.normalize(draft().copy(frequency = 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateTimes() {
        ScheduleRules.normalize(
            draft().copy(reminderTimes = listOf("08:00", "08:00"))
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidDay() {
        ScheduleRules.normalize(draft().copy(days = setOf(0)))
    }

    @Test
    fun rejectsInvalidTime() {
        val result = runCatching {
            ScheduleRules.normalize(
                draft().copy(reminderTimes = listOf("25:00", "20:00"))
            )
        }

        assertTrue(result.isFailure)
    }

    @Test
    fun everyOccurrenceHasUniqueIdentity() {
        val occurrences = OccurrencePlanner.expand(schedule(), now, jakarta)
        val ids = occurrences.map { it.id }

        assertTrue(ids.isNotEmpty())
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun excludesPastOccurrences() {
        // Pukul 09:00 Jakarta. Alarm 08:00 hari ini sudah lewat.
        val currentTime = Instant.parse("2030-01-01T02:00:00Z")
        val occurrences = OccurrencePlanner.expand(schedule(), currentTime, jakarta)

        assertTrue(occurrences.isNotEmpty())
        assertTrue(occurrences.all {
            it.triggerAtMillis > currentTime.toEpochMilli()
        })
        assertEquals(
            Instant.parse("2030-01-01T13:00:00Z").toEpochMilli(),
            occurrences.first().triggerAtMillis
        )
    }

    @Test
    fun disabledScheduleProducesNoAlarm() {
        val occurrences = OccurrencePlanner.expand(
            schedule().copy(enabled = false),
            now,
            jakarta
        )

        assertTrue(occurrences.isEmpty())
    }

    @Test
    fun editingRevisionChangesAlarmIdentity() {
        val original = OccurrencePlanner.expand(schedule(), now, jakarta)
        val edited = OccurrencePlanner.expand(
            schedule().copy(revision = "r2"),
            now,
            jakarta
        )

        assertTrue(original.isNotEmpty())
        assertEquals(original.size, edited.size)
        assertFalse(original.map { it.id }.toSet().any { id ->
            edited.any { it.id == id }
        })
        assertEquals(original.first().triggerAtMillis, edited.first().triggerAtMillis)
    }

    @Test
    fun sameOccurrenceUsesNewTimestampAfterTimezoneChange() {
        val id = "s1|r1|2030-01-01|20:00"
        val tokyo = ZoneId.of("Asia/Tokyo")

        val before = OccurrencePlanner.expand(schedule(), now, jakarta)
            .single { it.id == id }
        val after = OccurrencePlanner.expand(schedule(), now, tokyo)
            .single { it.id == id }

        assertEquals(
            Instant.parse("2030-01-01T13:00:00Z").toEpochMilli(),
            before.triggerAtMillis
        )
        assertEquals(
            Instant.parse("2030-01-01T11:00:00Z").toEpochMilli(),
            after.triggerAtMillis
        )
        assertNotEquals(before.triggerAtMillis, after.triggerAtMillis)
        assertEquals(
            after.triggerAtMillis,
            OccurrencePlanner.triggerForId(id, tokyo)
        )
    }

    @Test
    fun occurrenceInDaylightSavingGapIsRejected() {
        val newYork = ZoneId.of("America/New_York")

        assertNull(
            OccurrencePlanner.triggerForId(
                "s1|r1|2030-03-10|02:30",
                newYork
            )
        )
    }
}