package com.example.medtrack

import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.medtrack.repository.local.DatabaseMigrations
import com.example.medtrack.repository.local.IntegrationMigrations
import com.example.medtrack.repository.local.MedTrackDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntegrationMigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation,
        MedTrackDatabase::class.java
    )

    @Test
    fun migration2To5PreservesPatientAndAddsDefaults() {
        val name = "integration-v2-to-v5.db"

        helper.createDatabase(name, 2).use { db ->
            db.execSQL(INSERT_PROFILE)
            db.execSQL(INSERT_PATIENT)
        }

        helper.runMigrationsAndValidate(
            name,
            5,
            true,
            DatabaseMigrations.MIGRATION_2_3,
            DatabaseMigrations.MIGRATION_3_4,
            IntegrationMigrations.FROM_4
        ).use { db ->
            db.query(
                """
                SELECT name, gender, medicalNotes, backendId
                FROM patients
                WHERE id = 'patient'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Pasien Lama", cursor.getString(0))
                assertEquals("Not specified", cursor.getString(1))
                assertEquals("", cursor.getString(2))
                assertTrue(cursor.isNull(3))
            }

            assertNoForeignKeyViolations(db)
        }
    }

    @Test
    fun mainVersion4To5PreservesBackendIdAndCreatesAlarmTables() {
        val name = "integration-main-v4-to-v5.db"

        helper.createDatabase(name, 4).use { db ->
            db.execSQL(INSERT_PROFILE)
            db.execSQL(INSERT_PATIENT)
            db.execSQL(
                "UPDATE patients SET backendId = 'backend-patient' WHERE id = 'patient'"
            )
        }

        helper.runMigrationsAndValidate(
            name,
            5,
            true,
            IntegrationMigrations.FROM_4
        ).use { db ->
            db.query("SELECT backendId FROM patients WHERE id = 'patient'")
                .use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("backend-patient", cursor.getString(0))
                }

            db.query("SELECT COUNT(*) FROM alarm_occurrences").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }

            assertNoForeignKeyViolations(db)
        }
    }

    @Test
    fun alarmVersion4To5PreservesScheduleAndOccurrence() {
        val name = "integration-alarm-v4-to-v5.db"
        createLegacyAlarmDatabase(name)

        helper.runMigrationsAndValidate(
            name,
            5,
            true,
            IntegrationMigrations.FROM_4
        ).use { db ->
            db.query(
                """
                SELECT p.backendId, s.timesCsv, o.state, o.triggerAtMillis
                FROM patients p
                JOIN patient_schedules s ON s.patientId = p.id
                JOIN alarm_occurrences o ON o.scheduleId = s.id
                WHERE p.id = 'patient' AND o.id = 'occurrence'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(0))
                assertEquals("08:00", cursor.getString(1))
                assertEquals("SCHEDULED", cursor.getString(2))
                assertEquals(1_900_000_000_000L, cursor.getLong(3))
            }

            assertNoForeignKeyViolations(db)
        }
    }

    private fun createLegacyAlarmDatabase(name: String) {
        val context = instrumentation.targetContext
        context.deleteDatabase(name)

        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs()

        val schema = instrumentation.context.assets
            .open("legacy-schemas/alarm-v4.json")
            .bufferedReader()
            .use { reader -> JSONObject(reader.readText()).getJSONObject("database") }

        assertEquals(4, schema.getInt("version"))

        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.setForeignKeyConstraintsEnabled(true)

            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")

                db.execSQL(entity.getString("createSql").replace(TABLE_MARKER, table))

                val indices = entity.optJSONArray("indices") ?: continue
                for (indexPosition in 0 until indices.length()) {
                    val sql = indices.getJSONObject(indexPosition).getString("createSql")
                    db.execSQL(sql.replace(TABLE_MARKER, table))
                }
            }

            val setupQueries = schema.getJSONArray("setupQueries")
            for (index in 0 until setupQueries.length()) {
                db.execSQL(setupQueries.getString(index))
            }

            db.execSQL(INSERT_PROFILE)
            db.execSQL(INSERT_PATIENT)
            db.execSQL(
                """
                INSERT INTO patient_schedules (
                    id, patientId, revision, medicineName, dose, dosageForm,
                    daysCsv, frequency, timesCsv, enabled
                ) VALUES (
                    'schedule', 'patient', 'revision', 'Obat Uji', '1 tablet',
                    'Tablet', '1,2,3,4,5,6,7', 1, '08:00', 1
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO alarm_occurrences (
                    id, scheduleId, patientId, revision, triggerAtMillis, state
                ) VALUES (
                    'occurrence', 'schedule', 'patient', 'revision',
                    1900000000000, 'SCHEDULED'
                )
                """.trimIndent()
            )

            db.version = 4
        }
    }

    private fun assertNoForeignKeyViolations(db: SupportSQLiteDatabase) {
        db.query("PRAGMA foreign_key_check").use { cursor ->
            assertFalse(cursor.moveToFirst())
        }
    }

    private companion object {
        const val TABLE_MARKER = "\${TABLE_NAME}"

        const val INSERT_PROFILE = """
            INSERT INTO profiles(id, name, email, role)
            VALUES('owner', 'Owner', 'owner@test.local', 'CAREGIVER')
        """

        const val INSERT_PATIENT = """
            INSERT INTO patients(id, createdBy, name, age, emergencyContact)
            VALUES('patient', 'owner', 'Pasien Lama', 60, NULL)
        """
    }
}