package com.example.medtrack.ui.screens.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.repository.BackendApi
import kotlinx.coroutines.CancellationException

@Composable
fun CaregiverProfileRoute(
    onItemSelected: (Int) -> Unit,
    onLogoutClick: () -> Unit,
    onEditProfileClick: () -> Unit,
    canInteract: Boolean
) {
    val model: CaregiverProfileViewModel = hiltViewModel()
    val state by model.uiState.collectAsStateWithLifecycle()

    // hitung pasien & caregiver
    val sharing = (LocalContext.current.applicationContext as MedTrackApplication).sharingRepository
    val dataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()
    var patientCount by remember { mutableIntStateOf(0) }
    var caregiverCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.profile?.id, dataVersion) {
        try {
            patientCount = sharing.getAccessiblePatients().size
            caregiverCount = sharing.getConnections().connected.size
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            // pakai angka terakhir
        }
    }

    CaregiverProfileScreen(
        selectedIndex = 3,
        onItemSelected = onItemSelected,
        caregiverName = state.profile?.name
            ?: if (state.isLoading) "Loading..." else "Profile unavailable",
        email = state.profile?.email.orEmpty(),
        patientCount = patientCount,
        caregiverCount = caregiverCount,
        onLogoutClick = onLogoutClick,
        onEditProfileClick = onEditProfileClick,
        canEdit = canInteract && state.profile != null && !state.isLoading,
        profileMessage = state.error
    )
}