package com.example.medtrack.ui.screens.shared

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.di.PatientDeviceIdentifier
import com.example.medtrack.model.UserRole
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.PatientAuthApi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PatientSharedUiState(
    val caregivers: List<CaregiverSearchResult> = emptyList(),
    val isLoading: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PatientSharedViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    @PatientDeviceIdentifier private val deviceId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(PatientSharedUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                authRepository.currentUser,
                BackendApi.dataVersion
            ) { user, _ -> user }
                .collectLatest { user ->
                    if (user == null || user.role != UserRole.PATIENT) {
                        _uiState.value = PatientSharedUiState()
                        return@collectLatest
                    }
                    _uiState.update { it.copy(isLoading = it.caregivers.isEmpty()) }
                    try {
                        val caregivers = PatientAuthApi.getMyCaregivers(
                            patientId = user.id,
                            deviceId = deviceId
                        )
                        _uiState.value = PatientSharedUiState(
                            caregivers = caregivers,
                            isLoading = false
                        )
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                }
        }
    }
}
