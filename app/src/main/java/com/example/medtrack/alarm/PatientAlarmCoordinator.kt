package com.example.medtrack.alarm

import android.content.Context
import android.content.Intent
import androidx.room.withTransaction
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.local.AlarmOccurrenceEntity
import com.example.medtrack.repository.local.MedTrackDatabase
import com.example.medtrack.repository.local.toModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class PatientAlarmCoordinator(
    context: Context,
    private val db: MedTrackDatabase,
    private val auth: AuthRepository,
    private val scheduler: PatientAlarmScheduler
) {
    private val context =
        context.applicationContext

    private val dao =
        db.integrationDao()

    private val mutex =
        Mutex()

    private val prefs =
        context.getSharedPreferences(
            "patient_alarm_registry",
            Context.MODE_PRIVATE
        )

    private suspend fun ready(): AuthSession =
        withTimeout(4_000) {
            auth.sessionState.first {
                it !is AuthSession.Checking
            }
        }

    suspend fun reconcile() =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val session = ready()

                val user =
                    (session as? AuthSession.SignedIn)?.user

                val old = prefs
                    .getStringSet("ids", emptySet())
                    .orEmpty()
                    .toSet()

                if (
                    user == null ||
                    user.role != UserRole.PATIENT
                ) {
                    old.forEach(scheduler::cancel)

                    check(
                        prefs.edit()
                            .putStringSet("ids", emptySet())
                            .commit()
                    )

                    context.stopService(
                        Intent(
                            context,
                            PatientAlarmService::class.java
                        )
                    )

                    return@withLock
                }

                val now =
                    System.currentTimeMillis()

                val pending = db.withTransaction {
                    val rows =
                        dao.enabledSchedules(user.id)

                    val planned = rows.flatMap {
                        OccurrencePlanner.expand(
                            schedule = it.toModel(),
                            now = Instant.ofEpochMilli(now),
                            zone = ZoneId.systemDefault()
                        )
                    }

                    dao.insertOccurrences(
                        planned.map {
                            AlarmOccurrenceEntity(
                                id = it.id,
                                scheduleId = it.scheduleId,
                                patientId = it.patientId,
                                revision = it.revision,
                                triggerAtMillis = it.triggerAtMillis
                            )
                        }
                    )

                    dao.pruneOccurrences(
                        now - 30L * 24 * 60 * 60 * 1000
                    )

                    check(
                        auth.sessionState.value == session
                    )

                    dao.pendingOccurrences(
                        patientId = user.id,
                        cutoff = now - LATE_WINDOW
                    )
                }

                check(
                    auth.sessionState.value == session
                )

                val active =
                    if (
                        scheduler.allowed() &&
                        PatientAlarmNotification.allowed(context)
                    ) {
                        pending
                    } else {
                        emptyList()
                    }

                val ids =
                    active.map { it.id }.toSet()

                (old - ids).forEach(scheduler::cancel)

                check(
                    prefs.edit()
                        .putStringSet("ids", ids)
                        .commit()
                )

                active.forEach {
                    check(
                        auth.sessionState.value == session
                    )

                    scheduler.schedule(
                        it.id,
                        it.triggerAtMillis
                    )
                }
            }
        }

    suspend fun claim(
        id: String
    ): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val session = ready()

                val user =
                    (session as? AuthSession.SignedIn)?.user
                        ?: return@withLock false

                if (user.role != UserRole.PATIENT) {
                    return@withLock false
                }

                db.withTransaction {
                    val occurrence =
                        dao.validOccurrence(
                            id = id,
                            patientId = user.id
                        ) ?: return@withTransaction false

                    val now =
                        System.currentTimeMillis()

                    if (
                        now < occurrence.triggerAtMillis ||
                        now - occurrence.triggerAtMillis >
                        LATE_WINDOW
                    ) {
                        return@withTransaction false
                    }

                    check(
                        auth.sessionState.value == session
                    )

                    val claimed =
                        dao.claimOccurrence(id) == 1

                    check(
                        auth.sessionState.value == session
                    )

                    claimed
                }
            }
        }

    companion object {
        // Kebijakan pemulihan sementara.
        const val LATE_WINDOW =
            10 * 60 * 1000L
    }
}