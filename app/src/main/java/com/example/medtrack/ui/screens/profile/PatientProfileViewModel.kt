package com.example.medtrack.ui.screens.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.di.PatientDeviceIdentifier
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.PatientAuthApi
import com.example.medtrack.repository.PatientMedicationAccessDenied
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PatientProfileUiState(
    val patientName: String = "Patient",
    val age: Int = 0,
    val emergencyContact: String = "",
    val medicalNotes: String = "",
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val deviceAccessDenied: Boolean = false
)

@HiltViewModel
class PatientProfileViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    @PatientDeviceIdentifier private val deviceId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(PatientProfileUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                authRepository.currentUser,
                BackendApi.dataVersion
            ) { user, _ -> user }
                .collectLatest { user ->
                    if (user == null || user.role != UserRole.PATIENT) {
                        _uiState.value = PatientProfileUiState(isLoading = false)
                        return@collectLatest
                    }
                    _uiState.update { current ->
                        current.copy(
                            patientName = current.patientName.ifBlank { user.name ?: "Patient" },
                            isLoading = current.age == 0 && current.emergencyContact.isBlank(),
                            errorMessage = null
                        )
                    }
                    try {
                        val profile = PatientAuthApi.getMe(
                            patientId = user.id,
                            deviceId = deviceId
                        )
                        if (profile != null) {
                            _uiState.update {
                                it.copy(
                                    patientName = profile.name.ifBlank { user.name ?: "Patient" },
                                    age = profile.age,
                                    emergencyContact = profile.emergencyContact,
                                    medicalNotes = profile.medicalNotes,
                                    isLoading = false,
                                    errorMessage = null
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    patientName = user.name ?: it.patientName,
                                    isLoading = false,
                                    errorMessage = "Gagal memuat profil dari server."
                                )
                            }
                        }
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: PatientMedicationAccessDenied) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                deviceAccessDenied = true
                            )
                        }
                        runCatching { authRepository.logout() }
                    }
                }
        }
    }

    fun consumeErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun consumeDeviceAccessDenied() {
        _uiState.update { it.copy(deviceAccessDenied = false) }
    }
}
