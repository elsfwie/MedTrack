package com.example.medtrack.ui.screens.home

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
                model.markScheduleStatus(
                    item = item,
                    targetStatus = MedicationIntakeStatus.TAKEN
                ) { message ->
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
            onNotClick = { item ->
                model.markScheduleStatus(
                    item = item,
                    targetStatus = MedicationIntakeStatus.SKIPPED
                ) { message ->
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        )
    } else {
        PatientHomeScreen(
            uiState = state,
            onDateSelected = model::selectDate,
            onItemSelected = onItemSelected,
            onChecklistClick = { medication ->
                model.markPatientScheduleStatus(
                    medication = medication,
                    targetStatus = MedicationIntakeStatus.TAKEN
                ) { message ->
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
            onNotClick = { medication ->
                model.markPatientScheduleStatus(
                    medication = medication,
                    targetStatus = MedicationIntakeStatus.SKIPPED
                ) { message ->
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}