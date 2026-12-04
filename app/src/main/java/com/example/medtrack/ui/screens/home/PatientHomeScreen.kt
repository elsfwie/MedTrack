package com.example.medtrack.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.R
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.ui.components.MedTrackCalendar
import com.example.medtrack.ui.components.MedTrackHeader
import com.example.medtrack.ui.components.PatientBottomNavigationBar
import com.example.medtrack.ui.theme.MedTrackTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PatientCardBorderColor = Color(0xFF65A48F)
private val PatientCardTakenBackground = Color(0xFFB2D2C7)
private val PatientCardSkippedBackground = Color(0xFFFFB6B7)
private val PatientCardPendingBackground = Color.White
private val PatientTimelineColor = Color(0xFF0C3740)
private val PatientSubtitleColor = Color(0xFF568189)

@Composable
fun PatientHomeScreen(
    uiState: DashboardUiState = DashboardUiState(),
    onDateSelected: (LocalDate) -> Unit = {},
    onItemSelected: (Int) -> Unit = {},
    onChecklistClick: (MedicationSchedule) -> Unit = {},
    onNotClick: (MedicationSchedule) -> Unit = {}
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { MedTrackHeader() },
        bottomBar = {
            PatientBottomNavigationBar(
                selectedIndex = 0,
                onItemSelected = onItemSelected
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            MedTrackCalendar(
                selectedDate = uiState.date,
                onDateSelected = onDateSelected,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = 24.dp,
                        start = 24.dp,
                        end = 24.dp
                    )
            )

            PatientScheduleTimeline(
                uiState = uiState,
                onChecklistClick = onChecklistClick,
                onNotClick = onNotClick,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PatientScheduleTimeline(
    uiState: DashboardUiState,
    onChecklistClick: (MedicationSchedule) -> Unit,
    onNotClick: (MedicationSchedule) -> Unit,
    modifier: Modifier = Modifier
) {
    val error = uiState.error

    when {
        uiState.isLoading -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = PatientTimelineColor)
            }
        }

        error != null -> {
            Box(
                modifier = modifier.padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PatientTimelineColor
                )
            }
        }

        uiState.medications.isEmpty() -> {
            Box(
                modifier = modifier.padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No medication schedules for this date",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PatientSubtitleColor
                )
            }
        }

        else -> {
            val isToday = uiState.date == LocalDate.now()
            val now = rememberScheduleClock().value

            val (finishedSchedules, activeSchedules) = uiState.medications
                .partition { schedule ->
                    isScheduleSlotFinished(
                        date = uiState.date,
                        rawTime = schedule.time,
                        status = patientMedicationStatus(schedule.status),
                        now = now
                    )
                }

            val activeGroups = activeSchedules
                .groupBy { it.time.trim().ifEmpty { "--:--" } }
                .entries
                .sortedBy { parsePatientScheduleTime(it.key) }
            val finishedGroups = finishedSchedules
                .groupBy { it.time.trim().ifEmpty { "--:--" } }
                .entries
                .sortedByDescending { parsePatientScheduleTime(it.key) }

            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(
                    items = activeGroups,
                    key = { "active_${it.key}" }
                ) { (time, schedules) ->
                    PatientTimeGroupSection(
                        displayTime = formatPatientScheduleTime(time),
                        schedules = schedules,
                        isToday = isToday,
                        date = uiState.date,
                        now = now,
                        onChecklistClick = onChecklistClick,
                        onNotClick = onNotClick
                    )
                }

                if (finishedGroups.isNotEmpty()) {
                    item(key = "past_divider") {
                        DashboardEarlierTodayHeader()
                    }

                    items(
                        items = finishedGroups,
                        key = { "past_${it.key}" }
                    ) { (time, schedules) ->
                        PatientTimeGroupSection(
                            displayTime = formatPatientScheduleTime(time),
                            schedules = schedules,
                            isToday = isToday,
                            date = uiState.date,
                            now = now,
                            onChecklistClick = onChecklistClick,
                            onNotClick = onNotClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PatientTimeGroupSection(
    displayTime: String,
    schedules: List<MedicationSchedule>,
    isToday: Boolean,
    date: LocalDate,
    now: LocalDateTime,
    onChecklistClick: (MedicationSchedule) -> Unit,
    onNotClick: (MedicationSchedule) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = displayTime,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = PatientTimelineColor
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 22.dp, end = 14.dp, top = 2.dp, bottom = 2.dp)
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(
                        color = PatientTimelineColor,
                        shape = RoundedCornerShape(2.dp)
                    )
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                schedules.forEach { schedule ->
                    PatientMedicationCard(
                        schedule = schedule,
                        canMarkStatus = isToday,
                        autoMissed = isAutoMissedSchedule(
                            date = date,
                            rawTime = schedule.time,
                            status = patientMedicationStatus(schedule.status),
                            now = now
                        ),
                        onChecklistClick = { onChecklistClick(schedule) },
                        onNotClick = { onNotClick(schedule) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PatientMedicationCard(
    schedule: MedicationSchedule,
    canMarkStatus: Boolean,
    autoMissed: Boolean,
    onChecklistClick: () -> Unit,
    onNotClick: () -> Unit
) {
    val rawStatus = patientMedicationStatus(schedule.status)
    val status = if (autoMissed) MedicationIntakeStatus.SKIPPED else rawStatus
    val selectionLocked = rawStatus != MedicationIntakeStatus.PENDING
    val checklistEnabled =
        canMarkStatus && !selectionLocked && rawStatus != MedicationIntakeStatus.TAKEN
    val crossEnabled =
        canMarkStatus && !selectionLocked && rawStatus != MedicationIntakeStatus.SKIPPED

    val checklistAlpha =
        if (status == MedicationIntakeStatus.TAKEN || checklistEnabled) 1f else 0.45f
    val crossAlpha =
        if (status == MedicationIntakeStatus.SKIPPED || crossEnabled) 1f else 0.45f

    val backgroundColor = when (status) {
        MedicationIntakeStatus.TAKEN -> PatientCardTakenBackground
        MedicationIntakeStatus.SKIPPED -> PatientCardSkippedBackground
        MedicationIntakeStatus.PENDING -> PatientCardPendingBackground
    }

    val formattedTime = formatPatientScheduleTime(schedule.time)
        .takeIf { it.isNotBlank() && it != "--:--" }
        .orEmpty()

    val subtitleText = listOf(schedule.dose.trim(), formattedTime)
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = backgroundColor,
        border = BorderStroke(width = 1.5.dp, color = PatientCardBorderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Text(
                    text = schedule.medicineName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PatientTimelineColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (subtitleText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitleText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = PatientSubtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(
                        if (status == MedicationIntakeStatus.TAKEN) {
                            R.drawable.checklist_filled
                        } else {
                            R.drawable.checklist
                        }
                    ),
                    contentDescription = "Mark as taken",
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .alpha(checklistAlpha)
                        .clickable(
                            enabled = checklistEnabled,
                            onClick = onChecklistClick
                        )
                )

                Image(
                    painter = painterResource(
                        if (status == MedicationIntakeStatus.SKIPPED) {
                            R.drawable.not_filled
                        } else {
                            R.drawable.not
                        }
                    ),
                    contentDescription = "Mark as skipped",
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .alpha(crossAlpha)
                        .clickable(
                            enabled = crossEnabled,
                            onClick = onNotClick
                        )
                )
            }
        }
    }
}

private fun patientMedicationStatus(rawStatus: String): MedicationIntakeStatus =
    when (rawStatus.trim().lowercase(Locale.ROOT)) {
        "taken", "done", "completed" -> MedicationIntakeStatus.TAKEN
        "skipped", "not", "missed" -> MedicationIntakeStatus.SKIPPED
        else -> MedicationIntakeStatus.PENDING
    }

private fun formatPatientScheduleTime(rawTime: String): String {
    val clean = rawTime.trim()
    return runCatching {
        LocalTime.parse(clean).format(
            DateTimeFormatter.ofPattern("hh.mm a", Locale.ENGLISH)
        ).lowercase(Locale.ENGLISH)
    }.getOrDefault(clean)
}

private fun parsePatientScheduleTime(rawTime: String): LocalTime =
    runCatching { LocalTime.parse(rawTime) }.getOrDefault(LocalTime.MAX)

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun PatientScreenPreview() {
    MedTrackTheme {
        PatientHomeScreen(
            uiState = DashboardUiState(
                isLoading = false,
                medications = listOf(
                    MedicationSchedule(
                        ownerId = "p1",
                        id = "1",
                        date = LocalDate.now().toString(),
                        medicineName = "Paracetamol",
                        dose = "500mg",
                        time = "07:00",
                        status = "taken"
                    ),
                    MedicationSchedule(
                        ownerId = "p1",
                        id = "2",
                        date = LocalDate.now().toString(),
                        medicineName = "Vitamin C",
                        dose = "1000mg",
                        time = "07:00",
                        status = "skipped"
                    ),
                    MedicationSchedule(
                        ownerId = "p1",
                        id = "3",
                        date = LocalDate.now().toString(),
                        medicineName = "Amoxicillin",
                        dose = "500mg",
                        time = "08:00",
                        status = "Pending"
                    )
                )
            )
        )
    }
}