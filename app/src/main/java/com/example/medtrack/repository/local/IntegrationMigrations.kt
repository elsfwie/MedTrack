package com.example.medtrack.repository.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object IntegrationMigrations {

    val FROM_4 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val hasBackendId =
                db.query("PRAGMA table_info(`patients`)").use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    var found = false

                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameIndex) == "backendId") {
                            found = true
                            break
                        }
                    }

                    found
                }

            if (!hasBackendId) {
                db.execSQL(
                    "ALTER TABLE `patients` ADD COLUMN `backendId` TEXT"
                )
            }

            createTables(db)
        }
    }

    val FROM_2 = object : Migration(2, 4) {
        override fun migrate(
            db: SupportSQLiteDatabase
        ) {
            db.execSQL(
                """
                ALTER TABLE patients
                ADD COLUMN gender TEXT NOT NULL
                DEFAULT 'Not specified'
                """.trimIndent()
            )

            db.execSQL(
                """
                ALTER TABLE patients
                ADD COLUMN medicalNotes TEXT NOT NULL
                DEFAULT ''
                """.trimIndent()
            )

            createTables(db)
        }
    }

    val FROM_3 = object : Migration(3, 4) {
        override fun migrate(
            db: SupportSQLiteDatabase
        ) {
            createTables(db)
        }
    }

    private fun createTables(
        db: SupportSQLiteDatabase
    ) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS caregiver_connections (
                id TEXT NOT NULL PRIMARY KEY,
                pairKey TEXT NOT NULL,
                fromId TEXT NOT NULL,
                toId TEXT NOT NULL,
                status TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS
            index_caregiver_connections_pairKey
            ON caregiver_connections(pairKey)
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS patient_shares (
                patientId TEXT NOT NULL,
                caregiverId TEXT NOT NULL,
                connectionId TEXT NOT NULL,
                PRIMARY KEY(patientId, caregiverId),
                FOREIGN KEY(patientId)
                    REFERENCES patients(id)
                    ON UPDATE NO ACTION
                    ON DELETE CASCADE,
                FOREIGN KEY(connectionId)
                    REFERENCES caregiver_connections(id)
                    ON UPDATE NO ACTION
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS
            index_patient_shares_connectionId
            ON patient_shares(connectionId)
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS patient_schedules (
                id TEXT NOT NULL PRIMARY KEY,
                patientId TEXT NOT NULL,
                revision TEXT NOT NULL,
                medicineName TEXT NOT NULL,
                dose TEXT NOT NULL,
                dosageForm TEXT NOT NULL,
                daysCsv TEXT NOT NULL,
                frequency INTEGER NOT NULL,
                timesCsv TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                FOREIGN KEY(patientId)
                    REFERENCES patients(id)
                    ON UPDATE NO ACTION
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS
            index_patient_schedules_patientId
            ON patient_schedules(patientId)
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS alarm_occurrences (
                id TEXT NOT NULL PRIMARY KEY,
                scheduleId TEXT NOT NULL,
                patientId TEXT NOT NULL,
                revision TEXT NOT NULL,
                triggerAtMillis INTEGER NOT NULL,
                state TEXT NOT NULL,
                FOREIGN KEY(scheduleId)
                    REFERENCES patient_schedules(id)
                    ON UPDATE NO ACTION
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS
            index_alarm_occurrences_scheduleId
            ON alarm_occurrences(scheduleId)
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS
            index_alarm_occurrences_patientId
            ON alarm_occurrences(patientId)
            """.trimIndent()
        )
    }
}