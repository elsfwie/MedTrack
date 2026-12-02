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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.repository.PatientRepository
import kotlinx.coroutines.flow.Flow

@Composable
fun DashboardRoute(
    user: AuthUser,
    repository: LocalDataRepository,
    onItemSelected: (Int) -> Unit,
    remoteSchedules: Flow<List<MedicationSchedule>>? = null,
    patientRepository: PatientRepository? = null
) {
    val context = LocalContext.current
    val statusPreferences = remember(context) {
        context.getSharedPreferences("caregiver_dashboard_status", Context.MODE_PRIVATE)
    }

    val factory = remember(user.id, repository, remoteSchedules, patientRepository, statusPreferences) {
        viewModelFactory {
            initializer {
                DashboardViewModel(
                    user = user,
                    repository = repository,
                    savedStateHandle = createSavedStateHandle(),
                    remoteSchedules = remoteSchedules,
                    patientRepository = patientRepository,
                    statusPreferences = statusPreferences
                )
            }
        }
    }

    val model: DashboardViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()

    if (user.role == UserRole.CAREGIVER) {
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