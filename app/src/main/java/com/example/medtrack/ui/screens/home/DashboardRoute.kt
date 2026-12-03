package com.example.medtrack.ui.screens.home

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserRole

@Composable
fun DashboardRoute(
    role: UserRole,
    onItemSelected: (Int) -> Unit
) {
    val context = LocalContext.current
    val model: DashboardViewModel = hiltViewModel()
    val state by model.uiState.collectAsStateWithLifecycle()

    if (role == UserRole.CAREGIVER) {
        CaregiverHomeScreen(
            uiState = state,
            onDateSelected = model::selectDate,
            onItemSelected = onItemSelected,
            onChecklistClick = { item ->
                val newStatus = model.markScheduleStatus(item, MedicationIntakeStatus.TAKEN)
                showStatusToast(context, item, newStatus)
            },
            onNotClick = { item ->
                val newStatus = model.markScheduleStatus(item, MedicationIntakeStatus.SKIPPED)
                showStatusToast(context, item, newStatus)
            }
        )
    } else {
        PatientHomeScreen(
            uiState = state,
            onDateSelected = model::selectDate,
            onItemSelected = onItemSelected
        )
    }
}

private fun showStatusToast(
    context: Context,
    item: CaregiverScheduleItem,
    status: MedicationIntakeStatus
) {
    val message = when (status) {
        MedicationIntakeStatus.TAKEN ->
            "${item.patientName} has taken ${item.medicineName}."

        MedicationIntakeStatus.SKIPPED ->
            "${item.patientName} skipped ${item.medicineName}."

        MedicationIntakeStatus.PENDING ->
            "${item.patientName}'s ${item.medicineName} marked as pending."
    }
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun DashboardContent(
    uiState: DashboardUiState,
    onMedicationClick: ((MedicationSchedule) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val error = uiState.error

        when {
            uiState.isLoading -> {
                item { Text("Loading...") }
            }

            error != null -> {
                item { Text(error) }
            }

            uiState.medications.isEmpty() -> {
                item { Text("No medications for this date") }
            }

            else -> {
                item {
                    Text(
                        text = "Medications: ${uiState.medications.size}",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                items(
                    items = uiState.medications,
                    key = { it.id }
                ) { medication ->
                    val rowModifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)

                    Column(
                        modifier = if (onMedicationClick == null) {
                            rowModifier
                        } else {
                            rowModifier.clickable {
                                onMedicationClick(medication)
                            }
                        }
                    ) {
                        Text(
                            text = "${medication.time}  ${medication.medicineName}",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            text = "${medication.dose} · ${medication.status}",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
    }
}