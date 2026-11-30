package com.example.medtrack.ui.screens.patients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.validation.AuthValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModelProvider
import java.io.IOException


class AddPatientViewModel(
    private val repository: PatientRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddPatientUiState())
    val uiState = _uiState.asStateFlow()

    fun onNameChanged(value: String) {
        _uiState.update {
            it.copy(
                name = value,
                nameError = null,
                errorMessage = null
            )
        }
    }

    fun onGenderChanged(value: String) {
        _uiState.update {
            it.copy(
                gender = value,
                genderError = null,
                errorMessage = null
            )
        }
    }

    fun onAgeChanged(value: String) {
        if (value.length <= 3 && value.all(Char::isDigit)) {
            _uiState.update {
                it.copy(
                    age = value,
                    ageError = null,
                    errorMessage = null
                )
            }
        }
    }

    fun onCountryCodeChanged(value: String) {
        _uiState.update {
            it.copy(
                countryCode = value,
                phoneError = null
            )
        }
    }

    fun onPhoneChanged(value: String) {
        val maxDigits = AuthValidator.maxLocalPhoneDigits(
            _uiState.value.countryCode
        )
        val digits = value.filter(Char::isDigit)
        val containsOnlyPhoneCharacters = value.all { char ->
            char.isDigit() || char == ' ' || char == '-'
        }

        if (containsOnlyPhoneCharacters && digits.length <= maxDigits) {
            _uiState.update {
                it.copy(
                    phoneNumber = digits,
                    phoneError = null
                )
            }
        }
    }

    fun onMedicalNotesChanged(value: String) {
        _uiState.update {
            it.copy(medicalNotes = value)
        }
    }

    fun onEmergencyContactNameChanged(value: String) {
        _uiState.update {
            it.copy(
                emergencyContactName = value,
                emergencyContactNameError = null,
                errorMessage = null
            )
        }
    }

    fun submit() {
        val current = _uiState.value
        if (current.isSaving || current.isSaved) return

        val cleanName = current.name.trim()
        val parsedAge = current.age.toIntOrNull()

        val nameError =
            if (cleanName.isBlank()) "Nama pasien wajib diisi." else null

        val cleanEmergencyContactName = current.emergencyContactName.trim()
        val emergencyContactNameError =
            if (cleanEmergencyContactName.isBlank()) {
                "Nama kontak darurat wajib diisi."
            } else {
                null
            }

        val genderError =
            if (current.gender !in setOf("Male", "Female")) {
                "Pilih gender pasien."
            } else {
                null
            }

        val ageError = when {
            current.age.isBlank() -> "Umur wajib diisi."
            parsedAge == null -> "Umur harus berupa angka."
            parsedAge !in 0..150 -> "Umur harus antara 0 sampai 150."
            else -> null
        }

        val phoneError = AuthValidator.validateEmergencyContact(
            localPhone = current.phoneNumber,
            countryCode = current.countryCode
        )

        _uiState.update {
            it.copy(
                name = cleanName,
                emergencyContactName = cleanEmergencyContactName,
                nameError = nameError,
                genderError = genderError,
                ageError = ageError,
                emergencyContactNameError = emergencyContactNameError,
                phoneError = phoneError,
                errorMessage = null
            )
        }

        if (
            nameError != null ||
            genderError != null ||
            ageError != null ||
            emergencyContactNameError != null ||
            phoneError != null ||
            parsedAge == null
        ) {
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }

            // Backend asli dulu supaya pasien punya kode klaim. Kalau backend mati,
            // popup offline muncul di layar dan pasien BELUM disimpan di mana pun
            // (tidak ada risiko dobel saat "Try again"). "Use Dummy" lanjut tanpa backend.
            var backendCode: String? = null
            var backendId: String? = null
            if (!BackendApi.useDummy && BackendApi.token != null) {
                try {
                    val backendIdResult = BackendApi.createPatient(
                        name = cleanName,
                        age = parsedAge,
                        emergencyContact = "${current.countryCode} ${current.phoneNumber}"
                    )
                    backendId = backendIdResult
                    backendCode = BackendApi.makeCode(backendIdResult)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: IOException) {
                    BackendApi.offline.value = true
                    _uiState.update { it.copy(isSaving = false) }
                    return@launch
                } catch (exception: Exception) {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = "Pasien gagal disimpan. Coba lagi."
                        )
                    }
                    return@launch
                }
            }

            try {
                val savedPatient = repository.addPatient(
                    name = cleanName,
                    age = parsedAge,
                    emergencyContactName = cleanEmergencyContactName,
                    emergencyContact = "${current.countryCode} ${current.phoneNumber}",
                    gender = current.gender,
                    medicalNotes = current.medicalNotes.trim()
                )

                // Simpan id backend supaya detail pasien bisa menampilkan kode lagi.
                if (backendId != null) {
                    try {
                        repository.attachBackendId(savedPatient.id, backendId!!)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        // pasien tetap tersimpan, hanya link ke backend yang gagal
                    }
                }

                _uiState.update { it.copy(isSaved = true, claimCode = backendCode) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Pasien gagal disimpan. Coba lagi."
                    )
                }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    // menerima data, meneruskan, dan menyimpan
    fun submit(data: PatientFormData) {

        val contactParts = data.emergencyContact
            .trim()
            .split(Regex("\\s+"), limit = 2)

        val countryCode = contactParts.firstOrNull()
            ?.takeIf { it.startsWith("+") }
            ?: "+62"

        val phoneNumber = contactParts
            .getOrNull(1)
            .orEmpty()
            .filter(Char::isDigit)

        _uiState.update {
            it.copy(
                name = data.name,
                gender = data.gender,
                age = data.age.toString(),
                countryCode = countryCode,
                phoneNumber = phoneNumber,
                medicalNotes = data.medicalNotes
            )
        }

        // jalankan validasi dan simpan data.
        submit()
    }

    class Factory(
        private val repository: PatientRepository
    ) : ViewModelProvider.Factory {

        override fun <T : ViewModel> create(
            modelClass: Class<T>
        ): T {
            require(
                modelClass.isAssignableFrom(
                    AddPatientViewModel::class.java
                )
            )

            @Suppress("UNCHECKED_CAST")
            return AddPatientViewModel(repository) as T
        }
    }
}