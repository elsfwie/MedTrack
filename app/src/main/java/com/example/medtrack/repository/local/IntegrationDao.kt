package com.example.medtrack.repository.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.medtrack.model.UserProfile
import kotlinx.coroutines.flow.Flow

@Dao
interface IntegrationDao {

    @Query(
        "SELECT * FROM profiles WHERE id = :id LIMIT 1"
    )
    suspend fun profile(id: String): UserProfile?

    @Query(
        """
        SELECT * FROM profiles
        WHERE role = 'CAREGIVER'
        AND id != :me
        AND (
            instr(lower(name), lower(:query)) > 0
            OR instr(lower(email), lower(:query)) > 0
        )
        ORDER BY name COLLATE NOCASE
        """
    )
    suspend fun searchCaregivers(
        me: String,
        query: String
    ): List<UserProfile>

    @Query(
        """
        SELECT * FROM caregiver_connections
        WHERE fromId = :me OR toId = :me
        """
    )
    suspend fun connections(
        me: String
    ): List<ConnectionEntity>

    @Query(
        """
        SELECT * FROM caregiver_connections
        WHERE id = :id
        LIMIT 1
        """
    )
    suspend fun connection(
        id: String
    ): ConnectionEntity?

    @Query(
        """
        SELECT * FROM caregiver_connections
        WHERE pairKey = :pair
        LIMIT 1
        """
    )
    suspend fun connectionForPair(
        pair: String
    ): ConnectionEntity?

    @Insert
    suspend fun insertConnection(
        value: ConnectionEntity
    )

    @Query(
        """
        UPDATE caregiver_connections
        SET status = 'ACCEPTED'
        WHERE id = :id
        AND toId = :me
        AND status = 'PENDING'
        """
    )
    suspend fun accept(
        id: String,
        me: String
    ): Int

    @Query(
        """
        DELETE FROM caregiver_connections
        WHERE id = :id
        AND toId = :me
        AND status = 'PENDING'
        """
    )
    suspend fun decline(
        id: String,
        me: String
    ): Int

    @Query(
        """
    DELETE FROM caregiver_connections
    WHERE id = :id
    AND status = 'ACCEPTED'
    AND (fromId = :me OR toId = :me)
    """
    )
    suspend fun disconnect(
        id: String,
        me: String
    ): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertShare(
        value: PatientShareEntity
    )

    @Query(
        "SELECT * FROM patients WHERE id = :id LIMIT 1"
    )
    suspend fun patient(
        id: String
    ): PatientEntity?

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM patient_shares s
            JOIN caregiver_connections c
                ON c.id = s.connectionId
            JOIN patients p
                ON p.id = s.patientId
            WHERE s.patientId = :patientId
            AND s.caregiverId = :me
            AND c.status = 'ACCEPTED'
            AND (
                (c.fromId = p.createdBy AND c.toId = :me)
                OR
                (c.toId = p.createdBy AND c.fromId = :me)
            )
        )
        """
    )
    suspend fun hasShare(
        me: String,
        patientId: String
    ): Boolean

    @Query(
        """
        SELECT DISTINCT p.* FROM patients p
        LEFT JOIN patient_shares s
            ON s.patientId = p.id
            AND s.caregiverId = :me
        LEFT JOIN caregiver_connections c
            ON c.id = s.connectionId
        WHERE p.createdBy = :me OR (
            s.caregiverId = :me
            AND c.status = 'ACCEPTED'
            AND (
                (c.fromId = p.createdBy AND c.toId = :me)
                OR
                (c.toId = p.createdBy AND c.fromId = :me)
            )
        )
        ORDER BY p.name COLLATE NOCASE
        """
    )
    suspend fun accessiblePatients(
        me: String
    ): List<PatientEntity>

    @Insert
    suspend fun insertSchedule(
        value: PatientScheduleEntity
    )

    @Update
    suspend fun updateSchedule(
        value: PatientScheduleEntity
    ): Int

    @Query(
        """
        SELECT * FROM patient_schedules
        WHERE id = :id
        LIMIT 1
        """
    )
    suspend fun schedule(
        id: String
    ): PatientScheduleEntity?

    @Query(
        """
        SELECT * FROM patient_schedules
        WHERE patientId = :patientId
        ORDER BY medicineName
        """
    )
    fun observeSchedules(
        patientId: String
    ): Flow<List<PatientScheduleEntity>>

    @Query(
        """
        SELECT * FROM patient_schedules
        WHERE patientId = :patientId
        AND enabled = 1
        """
    )
    suspend fun enabledSchedules(
        patientId: String
    ): List<PatientScheduleEntity>

    @Query("SELECT * FROM patient_schedules")
    fun observeAllSchedules():
            Flow<List<PatientScheduleEntity>>

    @Query(
        "DELETE FROM patient_schedules WHERE id = :id"
    )
    suspend fun deleteSchedule(
        id: String
    ): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOccurrences(
        values: List<AlarmOccurrenceEntity>
    )

    @Query(
        """
        UPDATE alarm_occurrences
        SET triggerAtMillis = :triggerAtMillis
        WHERE id = :id
          AND state = 'SCHEDULED'
          AND triggerAtMillis != :triggerAtMillis
        """
    )
    suspend fun updatePendingTrigger(
        id: String,
        triggerAtMillis: Long
    )
    @Query(
        """
        DELETE FROM alarm_occurrences
        WHERE NOT EXISTS (
            SELECT 1 FROM patient_schedules s
            WHERE s.id = alarm_occurrences.scheduleId
            AND s.revision = alarm_occurrences.revision
            AND s.enabled = 1
        )
        OR triggerAtMillis < :cutoff
        """
    )
    suspend fun pruneOccurrences(
        cutoff: Long
    )

    @Query(
        """
        SELECT o.* FROM alarm_occurrences o
        JOIN patient_schedules s
            ON s.id = o.scheduleId
        WHERE o.patientId = :patientId
        AND s.patientId = :patientId
        AND o.revision = s.revision
        AND s.enabled = 1
        AND o.state = 'SCHEDULED'
        AND o.triggerAtMillis >= :cutoff
        """
    )
    suspend fun pendingOccurrences(
        patientId: String,
        cutoff: Long
    ): List<AlarmOccurrenceEntity>

    @Query(
        """
        SELECT o.* FROM alarm_occurrences o
        JOIN patient_schedules s
            ON s.id = o.scheduleId
        WHERE o.id = :id
        AND o.patientId = :patientId
        AND s.patientId = :patientId
        AND o.revision = s.revision
        AND s.enabled = 1
        LIMIT 1
        """
    )
    suspend fun validOccurrence(
        id: String,
        patientId: String
    ): AlarmOccurrenceEntity?

    @Query(
        """
        UPDATE alarm_occurrences
        SET state = 'RINGING'
        WHERE id = :id
        AND state = 'SCHEDULED'
        """
    )
    suspend fun claimOccurrence(
        id: String
    ): Int

    @Query(
        """
        SELECT o.* FROM alarm_occurrences o
        JOIN patient_schedules s
            ON s.id = o.scheduleId
        WHERE o.patientId = :patientId
        AND s.patientId = :patientId
        AND o.revision = s.revision
        AND s.enabled = 1
        AND o.state = 'RINGING'
        """
    )
    fun observeRinging(
        patientId: String
    ): Flow<List<AlarmOccurrenceEntity>>

    @Query(
        """
        UPDATE alarm_occurrences
        SET state = 'OPENED'
        WHERE patientId = :patientId
        AND state = 'RINGING'
        """
    )
    suspend fun markOpened(
        patientId: String
    )

    @Query(
        """
        SELECT o.* FROM alarm_occurrences o
        JOIN patient_schedules s
            ON s.id = o.scheduleId
        WHERE o.patientId = :patientId
        AND s.patientId = :patientId
        AND o.revision = s.revision
        AND s.enabled = 1
        AND o.state = 'RINGING'
        """
    )
    suspend fun ringingOccurrences(
        patientId: String
    ): List<AlarmOccurrenceEntity>

    @Query(
        """
        UPDATE alarm_occurrences
        SET state = 'OPENED'
        WHERE patientId = :patientId
        AND id IN (:ids)
        AND state = 'RINGING'
        """
    )
    suspend fun markRingingResolvedByIds(
        patientId: String,
        ids: List<String>
    )

    @Query(
        """
        UPDATE alarm_occurrences
        SET state = 'OPENED'
        WHERE patientId = :patientId
        AND scheduleId = :scheduleId
        AND (
            state = 'RINGING'
            OR (state = 'SCHEDULED' AND (id LIKE :snoozePattern OR id LIKE :todayPattern))
        )
        """
    )
    suspend fun resolveScheduleForToday(
        patientId: String,
        scheduleId: String,
        snoozePattern: String,
        todayPattern: String
    )
}