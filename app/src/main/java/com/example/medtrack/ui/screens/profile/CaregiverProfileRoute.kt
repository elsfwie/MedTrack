package com.example.medtrack.ui.screens.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.model.AuthUser
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.LocalDataRepository
import kotlinx.coroutines.CancellationException

@Composable
internal fun caregiverProfileViewModel(
    user: AuthUser,
    repository: LocalDataRepository
): CaregiverProfileViewModel {
    val factory = remember(user.id, repository) {
        viewModelFactory {
            initializer {
                CaregiverProfileViewModel(user, repository)
            }
        }
    }

    return viewModel(factory = factory)
}

@Composable
fun CaregiverProfileRoute(
    user: AuthUser,
    repository: LocalDataRepository,
    onItemSelected: (Int) -> Unit,
    onLogoutClick: () -> Unit,
    onEditProfileClick: () -> Unit,
    canInteract: Boolean
) {
    val model = caregiverProfileViewModel(user, repository)
    val state by model.uiState.collectAsStateWithLifecycle()

    // hitung pasien & caregiver
    val sharing = (LocalContext.current.applicationContext as MedTrackApplication).sharingRepository
    val dataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()
    var patientCount by remember { mutableIntStateOf(0) }
    var caregiverCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(user.id, dataVersion) {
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