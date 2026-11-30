package com.example.medtrack

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.medtrack.repository.local.IntegrationMigrations
import com.example.medtrack.repository.local.MedTrackDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntegrationMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MedTrackDatabase::class.java
    )

    @Test
    fun migration2To4PreservesPatient() {
        helper.createDatabase(DB_NAME, 2).apply {
            execSQL(
                """
                INSERT INTO profiles(id, name, email, role)
                VALUES(
                    'owner',
                    'Owner',
                    'owner@test.local',
                    'CAREGIVER'
                )
                """.trimIndent()
            )

            execSQL(
                """
                INSERT INTO patients(
                    id,
                    createdBy,
                    name,
                    age,
                    emergencyContact
                )
                VALUES(
                    'patient',
                    'owner',
                    'Pasien Lama',
                    60,
                    NULL
                )
                """.trimIndent()
            )

            close()
        }

        val db = helper.runMigrationsAndValidate(
            DB_NAME,
            4,
            true,
            IntegrationMigrations.FROM_2
        )

        db.query(
            """
            SELECT name, gender, medicalNotes
            FROM patients
            WHERE id = 'patient'
            """.trimIndent()
        ).use {
            check(it.moveToFirst())

            assertEquals(
                "Pasien Lama",
                it.getString(0)
            )

            assertEquals(
                "Not specified",
                it.getString(1)
            )

            assertEquals(
                "",
                it.getString(2)
            )
        }

        db.close()
    }

    companion object {
        private const val DB_NAME =
            "integration-migration-test.db"
    }
}