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
import com.example.medtrack.ui.components.CaregiverBottomNavigationBar
import com.example.medtrack.ui.components.MedTrackCalendar
import com.example.medtrack.ui.components.MedTrackHeader
import com.example.medtrack.ui.theme.MedTrackTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CardBorderColor = Color(0xFF65A48F)
private val CardTakenBackground = Color(0xFFB2D2C7)
private val CardSkippedBackground = Color(0xFFFFB6B7)
private val CardPendingBackground = Color(0xFFFFFFFF)
private val TimelineColor = Color(0xFF0C3740)
private val SubtitleColor = Color(0xFF568189)

@Composable
fun CaregiverHomeScreen(
    uiState: DashboardUiState = DashboardUiState(),
    onDateSelected: (LocalDate) -> Unit = {},
    onItemSelected: (Int) -> Unit = {},
    onChecklistClick: (CaregiverScheduleItem) -> Unit = {},
    onNotClick: (CaregiverScheduleItem) -> Unit = {}
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { MedTrackHeader() },
        bottomBar = {
            CaregiverBottomNavigationBar(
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
                    .padding(top = 20.dp, start = 20.dp, end = 20.dp)
            )

            CaregiverScheduleTimeline(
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
private fun CaregiverScheduleTimeline(
    uiState: DashboardUiState,
    onChecklistClick: (CaregiverScheduleItem) -> Unit,
    onNotClick: (CaregiverScheduleItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val error = uiState.error

    when {
        uiState.isLoading -> {
            Box(
                modifier = modifier,
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = TimelineColor)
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
                    color = TimelineColor
                )
            }
        }

        uiState.caregiverSchedules.isEmpty() -> {
            Box(
                modifier = modifier.padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No medication schedules for this date",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SubtitleColor
                )
            }
        }

        else -> {
            val now = rememberScheduleClock().value
            val canMarkStatus = uiState.date == LocalDate.now()

            val (finishedSchedules, activeSchedules) = uiState.caregiverSchedules
                .partition { item ->
                    isScheduleSlotFinished(
                        date = uiState.date,
                        rawTime = item.time,
                        status = item.status,
                        now = now
                    )
                }

            val activeGroups = activeSchedules
                .groupBy { it.time }
                .entries
                .sortedBy { parseScheduleTime(it.key) ?: LocalTime.MAX }
            val finishedGroups = finishedSchedules
                .groupBy { it.time }
                .entries
                .sortedByDescending { parseScheduleTime(it.key) ?: LocalTime.MIN }

            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(
                    items = activeGroups,
                    key = { "active_${it.key}" }
                ) { (time, itemsAtTime) ->
                    TimeGroupSection(
                        displayTime = formatScheduleTime(time),
                        schedules = itemsAtTime,
                        canMarkStatus = canMarkStatus,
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
                    ) { (time, itemsAtTime) ->
                        TimeGroupSection(
                            displayTime = formatScheduleTime(time),
                            schedules = itemsAtTime,
                            canMarkStatus = canMarkStatus,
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
private fun TimeGroupSection(
    displayTime: String,
    schedules: List<CaregiverScheduleItem>,
    canMarkStatus: Boolean,
    date: LocalDate,
    now: LocalDateTime,
    onChecklistClick: (CaregiverScheduleItem) -> Unit,
    onNotClick: (CaregiverScheduleItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = displayTime,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = TimelineColor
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
                        color = TimelineColor,
                        shape = RoundedCornerShape(2.dp)
                    )
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                schedules.forEach { item ->
                    CaregiverScheduleCard(
                        item = item,
                        canMarkStatus = canMarkStatus,
                        autoMissed = isAutoMissedSchedule(
                            date = date,
                            rawTime = item.time,
                            status = item.status,
                            now = now
                        ),
                        onChecklistClick = { onChecklistClick(item) },
                        onNotClick = { onNotClick(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CaregiverScheduleCard(
    item: CaregiverScheduleItem,
    canMarkStatus: Boolean,
    autoMissed: Boolean,
    onChecklistClick: () -> Unit,
    onNotClick: () -> Unit
) {
    val backgroundColor = when {
        item.status == MedicationIntakeStatus.TAKEN -> CardTakenBackground
        item.status == MedicationIntakeStatus.SKIPPED -> CardSkippedBackground
        autoMissed -> CardSkippedBackground
        else -> CardPendingBackground
    }

    val displayStatus = if (autoMissed) {
        MedicationIntakeStatus.SKIPPED
    } else {
        item.status
    }

    val selectionLocked = item.status != MedicationIntakeStatus.PENDING
    val checklistEnabled =
        canMarkStatus && !selectionLocked && item.status != MedicationIntakeStatus.TAKEN
    val crossEnabled =
        canMarkStatus && !selectionLocked && item.status != MedicationIntakeStatus.SKIPPED

    val checklistAlpha =
        if (displayStatus == MedicationIntakeStatus.TAKEN || checklistEnabled) 1f else 0.45f
    val crossAlpha =
        if (displayStatus == MedicationIntakeStatus.SKIPPED || crossEnabled) 1f else 0.45f

    val subtitleText = buildString {
        append(item.medicineName)
        if (item.dose.isNotBlank()) {
            append(" • ")
            append(item.dose)
        }
    }.trim()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = backgroundColor,
        border = BorderStroke(width = 1.5.dp, color = CardBorderColor)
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
                    text = item.patientName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TimelineColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (subtitleText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitleText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = SubtitleColor,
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
                        id = if (displayStatus == MedicationIntakeStatus.TAKEN) {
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
                        id = if (displayStatus == MedicationIntakeStatus.SKIPPED) {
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

private fun formatScheduleTime(rawTime: String): String {
    val clean = rawTime.trim()
    return runCatching {
        val parsed = LocalTime.parse(clean)
        parsed.format(
            DateTimeFormatter.ofPattern("hh.mm a", Locale.ENGLISH)
        ).lowercase(Locale.ENGLISH)
    }.getOrDefault(clean)
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun CaregiverHomePreview() {
    MedTrackTheme {
        CaregiverHomeScreen(
            uiState = DashboardUiState(
                isLoading = false,
                caregiverSchedules = listOf(
                    CaregiverScheduleItem(
                        id = "1",
                        patientId = "p1",
                        patientName = "Budi",
                        medicineName = "Paracetamol",
                        dose = "500mg",
                        time = "07:00",
                        status = MedicationIntakeStatus.TAKEN
                    ),
                    CaregiverScheduleItem(
                        id = "2",
                        patientId = "p2",
                        patientName = "Siti",
                        medicineName = "Paracetamol",
                        dose = "500mg",
                        time = "07:00",
                        status = MedicationIntakeStatus.SKIPPED
                    ),
                    CaregiverScheduleItem(
                        id = "3",
                        patientId = "p3",
                        patientName = "Rafi",
                        medicineName = "Paracetamol",
                        dose = "500mg",
                        time = "07:30",
                        status = MedicationIntakeStatus.PENDING
                    ),
                    CaregiverScheduleItem(
                        id = "4",
                        patientId = "p4",
                        patientName = "Shiva",
                        medicineName = "Paracetamol",
                        dose = "500mg",
                        time = "08:00",
                        status = MedicationIntakeStatus.PENDING
                    )
                )
            )
        )
    }
}