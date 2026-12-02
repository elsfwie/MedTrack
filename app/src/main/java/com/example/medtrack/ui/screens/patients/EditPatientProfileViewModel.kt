package com.example.medtrack.ui.screens.patients

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.validation.AuthValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditPatientProfileUiState(
    val initialData: PatientFormData? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class EditPatientProfileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: PatientRepository
) : ViewModel() {

    private val patientId: String =
        checkNotNull(savedStateHandle["patientId"])

    private val _uiState = MutableStateFlow(EditPatientProfileUiState())
    val uiState = _uiState.asStateFlow()

    init {
        loadPatient()
    }

    private fun loadPatient() {
        viewModelScope.launch {
            try {
                val patient = repository.getPatient(patientId)

                if (patient == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Pasien tidak ditemukan."
                        )
                    }
                    return@launch
                }

                val contactParts = patient.emergencyContact
                    .orEmpty()
                    .trim()
                    .split(Regex("\\s+"), limit = 2)

                val hasCountryCode =
                    contactParts.firstOrNull()?.startsWith("+") == true

                val formData = PatientFormData(
                    name = patient.name,
                    gender = patient.gender,
                    age = patient.age,
                    emergencyContactName =
                        patient.emergencyContactName.orEmpty(),
                    emergencyContact = if (hasCountryCode) {
                        "${contactParts[0]} ${contactParts.getOrNull(1).orEmpty()}"
                    } else {
                        "+62 ${patient.emergencyContact.orEmpty().filter(Char::isDigit)}"
                    },
                    medicalNotes = patient.medicalNotes
                )

                _uiState.update {
                    it.copy(
                        initialData = formData,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Gagal memuat data pasien."
                    )
                }
            }
        }
    }

    fun save(data: PatientFormData) {
        if (_uiState.value.isSaving) return

        val name = data.name.trim()
        val contactParts = data.emergencyContact
            .trim()
            .split(Regex("\\s+"), limit = 2)

        val countryCode = contactParts.firstOrNull()
            ?.takeIf { it.startsWith("+") }
            ?: "+62"

        val localPhone = contactParts
            .getOrNull(1)
            .orEmpty()
            .filter(Char::isDigit)

        val error = when {
            name.isBlank() -> "Nama pasien wajib diisi."
            data.age !in 0..150 -> "Umur harus antara 0 sampai 150."
            data.gender !in setOf("Male", "Female") ->
                "Pilih gender pasien."
            data.emergencyContactName.isBlank() ->
                "Nama kontak darurat wajib diisi."
            AuthValidator.validateEmergencyContact(
                localPhone = localPhone,
                countryCode = countryCode
            ) != null -> "Periksa kembali nomor telepon."
            else -> null
        }

        if (error != null) {
            _uiState.update { it.copy(errorMessage = error) }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSaving = true, errorMessage = null)
            }

            try {
                repository.updatePatient(
                    patientId = patientId,
                    emergencyContactName =
                        data.emergencyContactName.trim(),
                    name = name,
                    age = data.age,
                    emergencyContact = "$countryCode $localPhone",
                    gender = data.gender,
                    medicalNotes = data.medicalNotes.trim()
                )

                _uiState.update {
                    it.copy(isSaving = false, isSaved = true)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage =
                            exception.message ?: "Gagal menyimpan perubahan."
                    )
                }
            }
        }
    }
}