package com.example.medtrack.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.ui.theme.MedTrackDivider
import com.example.medtrack.ui.theme.MedTrackTertiary
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private const val SCHEDULE_CLOCK_REFRESH_MILLIS = 30_000L

private val LATE_WINDOW: Duration = Duration.ofHours(1)

@Composable
internal fun rememberScheduleClock(): State<LocalDateTime> =
    produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(SCHEDULE_CLOCK_REFRESH_MILLIS)
            value = LocalDateTime.now()
        }
    }

internal fun parseScheduleTime(rawTime: String): LocalTime? =
    runCatching { LocalTime.parse(rawTime.trim()) }.getOrNull()

internal fun isScheduleSlotFinished(
    date: LocalDate,
    rawTime: String,
    status: MedicationIntakeStatus,
    now: LocalDateTime
): Boolean {
    if (date != now.toLocalDate()) return false
    // Begitu caregiver / pasien memilih taken atau not taken, card langsung
    // pindah ke section "Earlier Today".
    if (status != MedicationIntakeStatus.PENDING) return true
    // Belum ada aksi: card baru pindah setelah lewat 1 jam dari jam jadwal.
    val time = parseScheduleTime(rawTime) ?: return false
    return !now.isBefore(LocalDateTime.of(date, time).plus(LATE_WINDOW))
}

internal fun isAutoMissedSchedule(
    date: LocalDate,
    rawTime: String,
    status: MedicationIntakeStatus,
    now: LocalDateTime
): Boolean {
    if (status != MedicationIntakeStatus.PENDING) return false
    return isScheduleSlotFinished(
        date = date,
        rawTime = rawTime,
        status = status,
        now = now
    )
}

@Composable
internal fun DashboardPastDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MedTrackDivider)
    )
}

@Composable
internal fun DashboardEarlierTodayHeader(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        DashboardPastDivider()

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "Earlier Today",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MedTrackTertiary
        )
    }
}
