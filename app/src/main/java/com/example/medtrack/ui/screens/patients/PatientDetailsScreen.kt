package com.example.medtrack.ui.screens.patients

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.medtrack.R
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.ui.components.Header
import com.example.medtrack.ui.components.OfflinePopup
import com.example.medtrack.ui.components.ShareCodeDialog
import com.example.medtrack.ui.theme.MedTrackTheme

// Warna Tema
private val primaryColor = Color(0xFF568189)
private val secondaryColor = Color(0xFFD5F3F3)
private val tertiaryColor = Color(0xFF0C3740)
private val dividerColor = Color(0xFF95AAAA)
private val grayTextColor = Color.Gray

// Model Dummy untuk Preview & Logika
data class PatientDetailsData(
    val name: String,
    val gender: String,
    val age: Int,
    val emergencyContactName: String,
    val emergencyContactNumber: String,
    val medicalNotes: String
)

data class PatientScheduleItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val medicineName: String,
    val dosage: String,
    val dosageForm: String,
    val intakeTiming: String,
    val selectedDays: Set<Int>,
    val reminderTimes: List<String>
)

@Composable
fun PatientDetailsScreen(
    patient: PatientDetailsData,
    schedules: List<PatientScheduleItem> = emptyList(),
    onBackClick: () -> Unit = {},
    onEditProfileClick: () -> Unit = {},
    onShareCodeClick: () -> Unit = {},
    onAddScheduleClick: () -> Unit = {},
    onScheduleClick: (PatientScheduleItem) -> Unit = {},
    onDeleteSchedules: (Set<String>) -> Unit = {},
    // kode klaim asli dari backend; null kalau pasien belum punya kode
    claimCode: String? = null,
    claimBoundInfo: String? = null,
    onRetryClaimCode: () -> Unit = {}
) {
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedScheduleIds by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

    val hasSchedule = schedules.isNotEmpty()
    val allScheduleIds = schedules.map { it.id }.toSet()
    val isAllSelected = allScheduleIds.isNotEmpty() && selectedScheduleIds.containsAll(allScheduleIds)

    fun clearSelection() {
        selectedScheduleIds = emptySet()
        isSelectionMode = false
    }

    fun toggleScheduleSelection(scheduleId: String) {
        selectedScheduleIds = if (scheduleId in selectedScheduleIds) {
            selectedScheduleIds - scheduleId
        } else {
            selectedScheduleIds + scheduleId
        }
    }

    LaunchedEffect(allScheduleIds) {
        val validSelection = selectedScheduleIds.intersect(allScheduleIds)
        if (validSelection != selectedScheduleIds) {
            selectedScheduleIds = validSelection
        }
        if (allScheduleIds.isEmpty() && isSelectionMode) {
            isSelectionMode = false
        }
    }

    BackHandler(enabled = isSelectionMode) {
        clearSelection()
    }

    Scaffold(
        topBar = {
            Header(
                title = "Patient Details",
                onBackClick = {
                    if (isSelectionMode) {
                        clearSelection()
                    } else {
                        onBackClick()
                    }
                }
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = isSelectionMode,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(top = 12.dp, bottom = 16.dp)
                            .height(64.dp)
                            .background(
                                color = tertiaryColor,
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(
                                        color = secondaryColor,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = selectedScheduleIds.size.toString(),
                                    color = tertiaryColor,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = if (selectedScheduleIds.size > 1) {
                                    "Selected Schedules"
                                } else {
                                    "Selected Schedule"
                                },
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }

                        IconButton(
                            onClick = {
                                if (selectedScheduleIds.isNotEmpty()) {
                                    showDeleteDialog = true
                                }
                            },
                            enabled = selectedScheduleIds.isNotEmpty(),
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    color = if (selectedScheduleIds.isNotEmpty()) {
                                        Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.5f)
                                    },
                                    shape = RoundedCornerShape(16.dp)
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete selected schedules",
                                tint = tertiaryColor
                            )
                        }
                    }
                }
            }
        },
        containerColor = Color.White
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            // Profile Image & Info
            Image(
                painter = painterResource(id = R.drawable.profile),
                contentDescription = "Profile",
                modifier = Modifier.size(100.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = patient.name,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = tertiaryColor
            )
            Text(
                text = "${patient.gender}, ${patient.age} yrs",
                fontSize = 16.sp,
                color = primaryColor
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Edit Profile & Share Code Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Edit Profile Button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onEditProfileClick() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.edit),
                        contentDescription = "Edit",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Edit Profile",
                        fontSize = 14.sp,
                        color = tertiaryColor,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Share Code Button
                Button(
                    onClick = {
                        showShareDialog = true // Buka dialog
                        onShareCodeClick() // Tetap panggil callback jika ada
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = secondaryColor,
                        contentColor = tertiaryColor
                    ),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = Color(0xFFBBDCDC)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.share_outline),
                            contentDescription = "Share",
                            modifier = Modifier.size(16.dp),
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = "Share Code",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF628489)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider(Modifier, thickness = 1.dp, color = dividerColor)
            Spacer(modifier = Modifier.height(16.dp))

            // Emergency Contact Section
            InfoSection(
                iconResId = R.drawable.phone,
                title = "Emergency Contact",
                content = "${patient.emergencyContactName} · ${patient.emergencyContactNumber}"
            )

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(Modifier, thickness = 1.dp, color = dividerColor)
            Spacer(modifier = Modifier.height(16.dp))

            // Medical Notes Section
            ExpandableInfoSection(
                iconResId = R.drawable.notes,
                title = "Medical Notes",
                content = if (patient.medicalNotes.isBlank()) "-" else patient.medicalNotes
            )

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(Modifier, thickness = 1.dp, color = dividerColor)
            Spacer(modifier = Modifier.height(16.dp))

            // Medication Schedule Section
            Column(modifier = Modifier.fillMaxWidth()) {
                // ikon + judul
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconContainer(R.drawable.pill)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Medication Schedule",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = tertiaryColor
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (hasSchedule) {
                    if (isSelectionMode) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedScheduleIds = if (isAllSelected) {
                                            emptySet()
                                        } else {
                                            allScheduleIds
                                        }
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isAllSelected) {
                                        Icons.Filled.CheckCircle
                                    } else {
                                        Icons.Outlined.RadioButtonUnchecked
                                    },
                                    contentDescription = "Select All",
                                    tint = tertiaryColor,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Select All",
                                    color = tertiaryColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Text(
                                text = "Cancel",
                                color = primaryColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { clearSelection() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "Tap a schedule to edit, or hold to delete.",
                            fontSize = 14.sp,
                            color = grayTextColor,
                            modifier = Modifier.padding(start = 48.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        schedules.forEach { item ->
                            ScheduleItemCard(
                                schedule = item,
                                isSelectionMode = isSelectionMode,
                                isSelected = item.id in selectedScheduleIds,
                                onClick = {
                                    if (isSelectionMode) {
                                        toggleScheduleSelection(item.id)
                                    } else {
                                        onScheduleClick(item)
                                    }
                                },
                                onLongClick = {
                                    if (!isSelectionMode) {
                                        isSelectionMode = true
                                        selectedScheduleIds = setOf(item.id)
                                    } else {
                                        toggleScheduleSelection(item.id)
                                    }
                                }
                            )
                        }
                    }

                    if (!isSelectionMode) {
                        Spacer(modifier = Modifier.height(16.dp))

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Button(
                                onClick = onAddScheduleClick,
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = primaryColor,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add",
                                    modifier = Modifier.size(16.dp),
                                    tint = Color.White
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Add Schedule",
                                    fontSize = 13.sp,
                                    color = Color.White
                                )
                            }
                        }
                    }
                } else {
                    // tampilan jadwal kosong (empty state)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "You haven't added any schedule for this patient.",
                            fontSize = 14.sp,
                            color = grayTextColor,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Tombol Add Schedule
                        Button(
                            onClick = onAddScheduleClick,
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryColor,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add",
                                modifier = Modifier.size(16.dp),
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Add Schedule",
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
    if (showDeleteDialog) {
        Dialog(
            onDismissRequest = { showDeleteDialog = false }
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (selectedScheduleIds.size > 1) {
                            "Remove Schedules?"
                        } else {
                            "Remove this Schedule?"
                        },
                        color = tertiaryColor,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = if (selectedScheduleIds.size > 1) {
                            "Do you want to remove these ${selectedScheduleIds.size} schedules from this patient?"
                        } else {
                            "Do you want to remove this schedule from this patient?"
                        },
                        color = primaryColor,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { showDeleteDialog = false },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = secondaryColor,
                                contentColor = primaryColor
                            ),
                            shape = RoundedCornerShape(24.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                        ) {
                            Text(
                                text = "Cancel",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                val idsToDelete = selectedScheduleIds
                                showDeleteDialog = false
                                clearSelection()
                                onDeleteSchedules(idsToDelete)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(24.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = "Yes, Remove",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    if (showShareDialog) {
        ShareCodeDialog(
            patientCode = claimCode ?: "-", // kode asli dari backend; "-" kalau pasien belum punya kode
            onDismiss = { showShareDialog = false },
            boundInfo = claimBoundInfo
        )
    }

    // Popup offline: backend tidak jalan saat mengambil kode -> coba lagi atau lewati.
    val backendOffline by BackendApi.offline.collectAsState()
    if (backendOffline) {
        OfflinePopup(
            onRetry = {
                BackendApi.offline.value = false
                onRetryClaimCode()
            },
            onUseDummy = {
                BackendApi.offline.value = false
            }
        )
    }
}

// membuat lingkaran untuk icon
@Composable
private fun IconContainer(iconResId: Int) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(secondaryColor, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconResId),
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
    }
}

// Komponen Bantuan untuk Section Biasa
@Composable
private fun InfoSection(iconResId: Int, title: String, content: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        IconContainer(iconResId)
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = tertiaryColor
            )
            Text(
                text = content,
                fontSize = 14.sp,
                color = primaryColor,
                lineHeight = 20.sp
            )
        }
    }
}

// Komponen Bantuan untuk Medical Notes (Expandable)
@Composable
private fun ExpandableInfoSection(iconResId: Int, title: String, content: String) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        IconContainer(iconResId)
        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            // Baris untuk Judul dan Tombol "See More"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = tertiaryColor,
                    modifier = Modifier.weight(1f)
                )

                // Area Klik untuk See More / See Less
                if (content != "-") {
                    Row(
                        modifier = Modifier
                            .clickable(onClick = { isExpanded = !isExpanded })
                            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isExpanded) "See Less" else "See More",
                            fontSize = 12.sp,
                            color = primaryColor,
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.Underline
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Teks Notes
            Text(
                text = content,
                fontSize = 14.sp,
                color = primaryColor,
                lineHeight = 20.sp,
                maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.animateContentSize()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScheduleItemCard(
    schedule: PatientScheduleItem,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val weekLetters = listOf("M", "T", "W", "T", "F", "S", "S")
    val formattedTimes = schedule.reminderTimes.joinToString(", ") { raw ->
        val clean = raw.trim()
        val hhMm = if (clean.length >= 5 && clean[2] == ':') clean.substring(0, 5) else clean
        hhMm.replace(":", ".")
    }
    val subtitle = buildString {
        append(formattedTimes)
        if (schedule.intakeTiming.isNotBlank()) {
            append(" · ${schedule.intakeTiming}")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (isSelectionMode && isSelected) {
                    secondaryColor.copy(alpha = 0.45f)
                } else {
                    Color.White
                }
            )
            .border(
                width = if (isSelectionMode && isSelected) 1.5.dp else 1.dp,
                color = if (isSelectionMode && isSelected) tertiaryColor else primaryColor,
                shape = RoundedCornerShape(18.dp)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (isSelectionMode) {
            Icon(
                imageVector = if (isSelected) {
                    Icons.Filled.CheckCircle
                } else {
                    Icons.Outlined.RadioButtonUnchecked
                },
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = tertiaryColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${schedule.medicineName} · ${schedule.dosage}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = tertiaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = grayTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            weekLetters.forEachIndexed { index, letter ->
                val isSelected = index in schedule.selectedDays
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(3.dp)
                                .background(tertiaryColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = letter,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) tertiaryColor else grayTextColor
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun PatientDetailsPreview() {
    MedTrackTheme {
        PatientDetailsScreen(
            patient = PatientDetailsData(
                name = "Anna",
                gender = "Female",
                age = 79,
                emergencyContactName = "Jane Doe",
                emergencyContactNumber = "0812-3451-6382",
                medicalNotes = "has a seafood allergy—specifically to shrimp—and I cannot take any medication that contains amoxicillin. Also allergic to peanuts and dust."
            )
        )
    }
}