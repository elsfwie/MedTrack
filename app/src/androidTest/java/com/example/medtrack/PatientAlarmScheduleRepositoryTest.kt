package com.example.medtrack

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.PatientAlarmScheduleRepository
import com.example.medtrack.repository.PatientMedicationAccessDenied
import com.example.medtrack.repository.local.AlarmOccurrenceEntity
import com.example.medtrack.repository.local.MedTrackDatabase
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PatientAlarmScheduleRepositoryTest {

    private lateinit var db: MedTrackDatabase
    private lateinit var repository: PatientAlarmScheduleRepository
    private lateinit var users: MutableStateFlow<AuthUser?>
    private lateinit var fetchSchedules: suspend (String) -> List<MedicationSchedule>

    private val patient = AuthUser(
        id = "patient-a",
        role = UserRole.PATIENT,
        name = "Pasien Uji"
    )

    private val medication = MedicationSchedule(
        ownerId = patient.id,
        id = "medication-a",
        date = "2030-01-01",
        medicineName = "Obat Uji",
        dose = "1 tablet",
        time = "08:00",
        status = "Pending"
    )

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, MedTrackDatabase::class.java)
            .build()
        users = MutableStateFlow<AuthUser?>(patient)
        fetchSchedules = { patientId ->
            assertEquals(patient.id, patientId)
            listOf(medication)
        }

        repository = PatientAlarmScheduleRepository(
            db = db,
            users = users,
            fetch = { patientId -> fetchSchedules(patientId) }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun networkFailurePreservesCachedSchedule() = runBlocking {
        repository.refresh(patient)
        val dao = db.integrationDao()
        val before = dao.observeSchedules(patient.id).first().single()

        fetchSchedules = { throw IOException("Offline") }
        val failure = runCatching { repository.refresh(patient) }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertEquals(before, dao.observeSchedules(patient.id).first().single())
    }

    @Test
    fun successfulEmptyResponseRemovesScheduleAndOccurrence() = runBlocking {
        repository.refresh(patient)
        val dao = db.integrationDao()
        val schedule = dao.observeSchedules(patient.id).first().single()
        val occurrence = AlarmOccurrenceEntity(
            id = "occurrence-a",
            scheduleId = schedule.id,
            patientId = patient.id,
            revision = schedule.revision,
            triggerAtMillis = 1_900_000_000_000L
        )

        dao.insertOccurrences(listOf(occurrence))
        assertTrue(dao.pendingOccurrences(patient.id, 0L).any {
            it.id == occurrence.id
        })

        fetchSchedules = { emptyList() }
        assertTrue(repository.refresh(patient).isEmpty())

        assertTrue(dao.observeSchedules(patient.id).first().isEmpty())

        // Cek tabel langsung agar test juga membuktikan foreign key cascade.
        db.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM alarm_occurrences"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    @Test
    fun unchangedScheduleKeepsRevisionAndChangedTimeCreatesNewRevision() = runBlocking {
        repository.refresh(patient)
        val dao = db.integrationDao()
        val original = dao.observeSchedules(patient.id).first().single()

        repository.refresh(patient)
        assertEquals(original, dao.observeSchedules(patient.id).first().single())

        fetchSchedules = { listOf(medication.copy(time = "09:30")) }
        repository.refresh(patient)

        val updated = dao.observeSchedules(patient.id).first().single()
        assertEquals(original.id, updated.id)
        assertEquals("09:30", updated.timesCsv)
        assertNotEquals(original.revision, updated.revision)
    }

    @Test
    fun deniedDeviceAccessClearsCachedSchedule() = runBlocking {
        repository.refresh(patient)
        val dao = db.integrationDao()
        assertEquals(1, dao.observeSchedules(patient.id).first().size)

        fetchSchedules = { throw PatientMedicationAccessDenied() }
        val failure = runCatching { repository.refresh(patient) }.exceptionOrNull()

        assertTrue(failure is PatientMedicationAccessDenied)
        assertTrue(dao.observeSchedules(patient.id).first().isEmpty())
    }

    @Test
    fun responseFromPreviousSessionIsNotWritten() = runBlocking {
        val otherPatient = patient.copy(id = "patient-b")

        fetchSchedules = {
            users.value = otherPatient
            listOf(medication)
        }

        val failure = runCatching { repository.refresh(patient) }.exceptionOrNull()
        val dao = db.integrationDao()

        assertTrue(failure is IllegalStateException)
        assertNull(dao.patient(patient.id))
        assertTrue(dao.observeSchedules(patient.id).first().isEmpty())
        assertTrue(dao.observeSchedules(otherPatient.id).first().isEmpty())
    }
}