package com.example.medtrack.alarm

import com.example.medtrack.model.PatientSchedule
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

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
        if (!schedule.enabled) {
            return emptyList()
        }

        val today = now.atZone(zone).toLocalDate()

        return buildList {
            for (offset in 0L..7L) {
                val date = today.plusDays(offset)

                if (
                    date.dayOfWeek.value !in schedule.days
                ) {
                    continue
                }

                for (timeText in schedule.reminderTimes) {
                    val local =
                        date.atTime(LocalTime.parse(timeText))

                    val offsets =
                        zone.rules.getValidOffsets(local)

                    // Jangan menebak waktu DST yang hilang/ambigu.
                    if (offsets.size != 1) {
                        continue
                    }

                    val instant =
                        local.toInstant(offsets.single())

                    if (!instant.isAfter(now)) {
                        continue
                    }

                    add(
                        PlannedOccurrence(
                            id =
                                "${schedule.id}|${schedule.revision}|$date|$timeText",
                            scheduleId = schedule.id,
                            patientId = schedule.patientId,
                            revision = schedule.revision,
                            triggerAtMillis = instant.toEpochMilli()
                        )
                    )
                }
            }
        }.sortedBy {
            it.triggerAtMillis
        }
    }
}