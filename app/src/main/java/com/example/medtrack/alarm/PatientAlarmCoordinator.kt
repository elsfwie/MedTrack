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
import java.time.LocalDate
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
    private val context = context.applicationContext
    private val dao = db.integrationDao()
    private val mutex = Mutex()

    private val prefs = this.context.getSharedPreferences(
        "patient_alarm_registry",
        Context.MODE_PRIVATE
    )

    suspend fun reconcile() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val session = ready()
            val user = (session as? AuthSession.SignedIn)?.user
            val previousIds = prefs.getStringSet("ids", emptySet())
                .orEmpty()
                .toSet()

            if (user == null || user.role != UserRole.PATIENT) {
                previousIds.forEach(scheduler::cancel)
                saveRegisteredIds(emptySet())

                context.stopService(
                    Intent(context, PatientAlarmService::class.java)
                )
                return@withLock
            }

            val now = System.currentTimeMillis()
            val instant = Instant.ofEpochMilli(now)
            val zone = ZoneId.systemDefault()

            val pending = db.withTransaction {
                checkSession(session)

                val planned = dao.enabledSchedules(user.id).flatMap { row ->
                    OccurrencePlanner.expand(row.toModel(), instant, zone)
                }

                dao.insertOccurrences(
                    planned.map { occurrence ->
                        AlarmOccurrenceEntity(
                            id = occurrence.id,
                            scheduleId = occurrence.scheduleId,
                            patientId = occurrence.patientId,
                            revision = occurrence.revision,
                            triggerAtMillis = occurrence.triggerAtMillis
                        )
                    }
                )

                for (occurrence in planned) {
                    dao.updatePendingTrigger(
                        id = occurrence.id,
                        triggerAtMillis = occurrence.triggerAtMillis
                    )
                }

                dao.pruneOccurrences(now - RETENTION_WINDOW)
                checkSession(session)

                dao.pendingOccurrences(
                    patientId = user.id,
                    cutoff = now - LATE_WINDOW
                ).filter { occurrence ->
                    OccurrencePlanner.triggerForId(occurrence.id, zone) ==
                            occurrence.triggerAtMillis
                }
            }

            checkSession(session)

            val active = if (alarmsAllowed()) pending else emptyList()
            val activeIds = active.map { it.id }.toSet()

            (previousIds - activeIds).forEach(scheduler::cancel)

            // Simpan ID sebelum pendaftaran agar bisa dibatalkan saat rekonsiliasi berikutnya.
            saveRegisteredIds(activeIds)

            for (occurrence in active) {
                checkSession(session)
                scheduler.schedule(occurrence.id, occurrence.triggerAtMillis)
            }
        }
    }

    suspend fun claim(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val session = ready()
            val user = (session as? AuthSession.SignedIn)?.user
                ?: return@withLock false

            if (user.role != UserRole.PATIENT || !alarmsAllowed()) {
                return@withLock false
            }

            db.withTransaction {
                val occurrence = dao.validOccurrence(id, user.id)
                    ?: return@withTransaction false

                val expectedTime = OccurrencePlanner.triggerForId(
                    occurrence.id,
                    ZoneId.systemDefault()
                )

                if (expectedTime != occurrence.triggerAtMillis) {
                    return@withTransaction false
                }

                val now = System.currentTimeMillis()
                if (
                    now < occurrence.triggerAtMillis ||
                    now - occurrence.triggerAtMillis > LATE_WINDOW
                ) {
                    return@withTransaction false
                }

                checkSession(session)
                val claimed = dao.claimOccurrence(id) == 1
                checkSession(session)
                claimed
            }
        }
    }

    suspend fun snooze(
        ids: Set<String> = emptySet(),
        delayMillis: Long = SNOOZE_DURATION_MILLIS
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val session = ready()
            val user = (session as? AuthSession.SignedIn)?.user ?: return@withLock
            if (user.role != UserRole.PATIENT) return@withLock

            val snoozeAt = System.currentTimeMillis() + delayMillis
            val snoozed = db.withTransaction {
                checkSession(session)

                val ringing = dao.ringingOccurrences(user.id)
                val targets = if (ids.isEmpty()) {
                    ringing
                } else {
                    ringing.filter { it.id in ids }.ifEmpty { ringing }
                }

                if (targets.isEmpty()) {
                    return@withTransaction emptyList<AlarmOccurrenceEntity>()
                }

                dao.markRingingResolvedByIds(
                    patientId = user.id,
                    ids = targets.map { it.id }
                )

                val created = targets
                    .distinctBy { it.scheduleId }
                    .map { row ->
                        AlarmOccurrenceEntity(
                            id = OccurrencePlanner.snoozeId(
                                scheduleId = row.scheduleId,
                                revision = row.revision,
                                triggerAtMillis = snoozeAt
                            ),
                            scheduleId = row.scheduleId,
                            patientId = row.patientId,
                            revision = row.revision,
                            triggerAtMillis = snoozeAt,
                            state = "SCHEDULED"
                        )
                    }

                dao.insertOccurrences(created)
                checkSession(session)
                created
            }

            if (snoozed.isNotEmpty() && alarmsAllowed()) {
                val previousIds = prefs.getStringSet("ids", emptySet()).orEmpty().toSet()
                val newIds = snoozed.map { it.id }.toSet()
                saveRegisteredIds(previousIds + newIds)
                for (occurrence in snoozed) {
                    checkSession(session)
                    scheduler.schedule(occurrence.id, occurrence.triggerAtMillis)
                }
            }
        }
    }

    suspend fun resolveSchedule(
        patientId: String,
        scheduleId: String
    ) = withContext(Dispatchers.IO) {
        val today = LocalDate.now().toString()
        dao.resolveScheduleForToday(
            patientId = patientId,
            scheduleId = scheduleId,
            snoozePattern = "%|${OccurrencePlanner.SNOOZE_MARKER}|%",
            todayPattern = "%|$today|%"
        )
        runCatching { reconcile() }
    }

    private suspend fun ready(): AuthSession =
        withTimeout(4_000L) {
            auth.sessionState.first { it !is AuthSession.Checking }
        }

    private fun checkSession(expected: AuthSession) {
        check(auth.sessionState.value == expected) {
            "Sesi berubah saat memproses alarm."
        }
    }

    // cukup izin notifikasi
    private fun alarmsAllowed(): Boolean =
        PatientAlarmNotification.allowed(context)

    private fun saveRegisteredIds(ids: Set<String>) {
        check(prefs.edit().putStringSet("ids", ids).commit()) {
            "Daftar alarm terdaftar gagal disimpan."
        }
    }

    companion object {
        const val LATE_WINDOW = 10 * 60 * 1_000L
        const val SNOOZE_DURATION_MILLIS = 5 * 60 * 1_000L
        private const val RETENTION_WINDOW = 30L * 24 * 60 * 60 * 1_000
    }
}