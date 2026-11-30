package com.example.medtrack

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.PatientScheduleDraft
import com.example.medtrack.model.UserProfile
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.LocalPatientScheduleRepository
import com.example.medtrack.repository.LocalSharingRepository
import com.example.medtrack.repository.local.MedTrackDatabase
import com.example.medtrack.repository.local.PatientEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PatientIntegrationTest {

    private val context =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext

    private lateinit var db: MedTrackDatabase

    private val users =
        MutableStateFlow<AuthUser?>(null)

    private val a = AuthUser(
        "a",
        UserRole.CAREGIVER,
        "a@test.local",
        "A"
    )

    private val b = AuthUser(
        "b",
        UserRole.CAREGIVER,
        "b@test.local",
        "B"
    )

    private val c = AuthUser(
        "c",
        UserRole.CAREGIVER,
        "c@test.local",
        "C"
    )

    private fun open() =
        Room.databaseBuilder(
            context,
            MedTrackDatabase::class.java,
            DB_NAME
        ).build()

    private fun sharing() =
        LocalSharingRepository(db, users)

    private fun schedules() =
        LocalPatientScheduleRepository(db, users)

    private fun draft() =
        PatientScheduleDraft(
            medicineName = "Obat contoh",
            dose = "Dosis contoh",
            dosageForm = "Tablet",
            days = setOf(1, 3, 5),
            frequency = 2,
            reminderTimes = listOf(
                "08:00",
                "20:00"
            )
        )

    @Before
    fun setup() = runBlocking {
        context.deleteDatabase(DB_NAME)
        db = open()

        listOf(a, b, c).forEach {
            db.medTrackDao().insertProfile(
                UserProfile(
                    id = it.id,
                    name = it.name!!,
                    email = it.email!!,
                    role = it.role.name
                )
            )
        }

        db.patientDao().insertPatient(
            PatientEntity(
                id = "p1",
                createdBy = a.id,
                name = "Pasien Uji",
                age = 60,
                emergencyContact = null
            )
        )

        users.value = a
    }

    @After
    fun cleanup() {
        db.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun cannotShareBeforeConnectionIsAccepted() =
        runBlocking {
            sharing().sendConnectionRequest(b.id)

            assertTrue(
                runCatching {
                    sharing().sharePatient(
                        "p1",
                        b.id
                    )
                }.isFailure
            )
        }

    @Test
    fun onlyRecipientCanAcceptRequest() =
        runBlocking {
            sharing().sendConnectionRequest(b.id)

            val request =
                sharing().getConnections()
                    .sent.single()

            users.value = c

            assertTrue(
                runCatching {
                    sharing().acceptConnectionRequest(
                        request.connectionId
                    )
                }.isFailure
            )
        }

    @Test
    fun sharedWithMeContainsOnlyExplicitlySharedPatients() =
        runBlocking {
            sharing().sendConnectionRequest(b.id)

            val id =
                sharing().getConnections()
                    .sent.single()
                    .connectionId

            users.value = b
            sharing().acceptConnectionRequest(id)

            assertTrue(
                sharing().getAccessiblePatients().isEmpty()
            )

            users.value = a
            sharing().sharePatient("p1", b.id)

            users.value = b

            val result =
                sharing().getAccessiblePatients()

            assertEquals(
                listOf("p1"),
                result.map { it.id }
            )

            assertNotNull(
                result.single().sharedBy
            )

            users.value = c

            assertTrue(
                sharing().getAccessiblePatients().isEmpty()
            )
        }

    @Test
    fun schedulePersistsAfterDatabaseReopen() =
        runBlocking {
            val saved =
                schedules().create("p1", draft())

            db.close()
            db = open()

            val loaded =
                schedules().observeSchedules("p1")
                    .first()
                    .single()

            assertEquals(saved.id, loaded.id)
            assertEquals("p1", loaded.patientId)

            assertEquals(
                setOf(1, 3, 5),
                loaded.days
            )

            assertEquals(
                listOf("08:00", "20:00"),
                loaded.reminderTimes
            )

            assertEquals(2, loaded.frequency)
        }

    @Test
    fun scheduleSupportsUpdateAndDelete() =
        runBlocking {
            val saved =
                schedules().create("p1", draft())

            schedules().update(
                saved.id,
                draft().copy(
                    medicineName = "Nama baru"
                )
            )

            val updated =
                schedules().observeSchedules("p1")
                    .first()
                    .single()

            assertEquals(
                "Nama baru",
                updated.medicineName
            )

            assertNotEquals(
                saved.revision,
                updated.revision
            )

            schedules().delete(saved.id)

            assertTrue(
                schedules().observeSchedules("p1")
                    .first()
                    .isEmpty()
            )
        }

    @Test
    fun anotherCaregiverCannotModifySchedule() =
        runBlocking {
            val saved =
                schedules().create("p1", draft())

            users.value = b

            assertTrue(
                runCatching {
                    schedules().delete(saved.id)
                }.isFailure
            )

            assertTrue(
                runCatching {
                    schedules().update(
                        saved.id,
                        draft()
                    )
                }.isFailure
            )

            assertTrue(
                schedules().observeSchedules("p1")
                    .first()
                    .isEmpty()
            )
        }

    companion object {
        private const val DB_NAME =
            "patient-integration-test.db"
    }
}