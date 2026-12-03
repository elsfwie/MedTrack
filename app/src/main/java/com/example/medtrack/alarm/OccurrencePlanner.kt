package com.example.medtrack.alarm

import com.example.medtrack.model.PatientSchedule
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

data class PlannedOccurrence(
    val id: String,
    val scheduleId: String,
    val patientId: String,
    val revision: String,
    val triggerAtMillis: Long
)

object OccurrencePlanner {

    fun expand(
        schedule: PatientSchedule,
        now: Instant,
        zone: ZoneId
    ): List<PlannedOccurrence> {
        if (!schedule.enabled) return emptyList()

        val today = now.atZone(zone).toLocalDate()

        return buildList {
            for (offset in 0L..7L) {
                val date = today.plusDays(offset)
                if (date.dayOfWeek.value !in schedule.days) continue

                for (timeText in schedule.reminderTimes) {
                    val time = try {
                        LocalTime.parse(timeText)
                    } catch (_: DateTimeParseException) {
                        continue
                    }

                    val instant = resolveInstant(date.atTime(time), zone)
                        ?: continue

                    if (instant.isBefore(now.minusMillis(LOGIN_GRACE_WINDOW_MILLIS))) continue

                    add(
                        PlannedOccurrence(
                            id = "${schedule.id}|${schedule.revision}|$date|$timeText",
                            scheduleId = schedule.id,
                            patientId = schedule.patientId,
                            revision = schedule.revision,
                            triggerAtMillis = instant.toEpochMilli()
                        )
                    )
                }
            }
        }.sortedBy { it.triggerAtMillis }
    }

    fun triggerForId(id: String, zone: ZoneId): Long? {
        val parts = id.split('|')
        if (parts.size != 4) return null

        if (parts[2] == SNOOZE_MARKER) {
            return parts[3].toLongOrNull()
        }

        val local = try {
            LocalDateTime.parse("${parts[2]}T${parts[3]}")
        } catch (_: DateTimeParseException) {
            return null
        }

        return resolveInstant(local, zone)?.toEpochMilli()
    }

    fun snoozeId(
        scheduleId: String,
        revision: String,
        triggerAtMillis: Long
    ): String = "$scheduleId|$revision|$SNOOZE_MARKER|$triggerAtMillis"

    const val SNOOZE_MARKER = "SNOOZE"
    const val LOGIN_GRACE_WINDOW_MILLIS = 60_000L

    private fun resolveInstant(
        local: LocalDateTime,
        zone: ZoneId
    ): Instant? {
        // Lewati jam lokal yang hilang atau ambigu saat perubahan DST.
        val offset = zone.rules.getValidOffsets(local).singleOrNull()
            ?: return null

        return local.toInstant(offset)
    }
}