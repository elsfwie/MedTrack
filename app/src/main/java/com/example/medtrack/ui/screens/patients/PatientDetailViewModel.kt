package com.example.medtrack.ui.screens.patients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.PatientRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModelProvider
import java.io.IOException

class PatientDetailViewModel(
    private val patientId: String,
    private val repository: PatientRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PatientDetailUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val patient = repository.getPatient(patientId)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        patient = patient,
                        errorMessage = if (patient == null) {
                            "Pasien tidak ditemukan."
                        } else {
                            null
                        }
                    )
                }
                if (patient != null) {
                    loadClaimCode()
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

        // polling, supaya perubahan dari luar HP ini ikut muncul
        viewModelScope.launch {
            while (true) {
                delay(10_000)
                refresh()
            }
        }
    }

    // Muat ulang pasien tanpa spinner/error. Dipanggil saat layar kembali tampil
    // (mis. habis Edit Profile) dan oleh polling.
    fun refresh() {
        viewModelScope.launch {
            try {
                val patient = repository.getPatient(patientId) ?: return@launch
                _uiState.update { it.copy(patient = patient, errorMessage = null) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                // gagal sementara, pakai data terakhir
            }
        }
    }

    // Ambil kode klaim pasien dari backend, supaya bisa ditampilkan ulang kapan saja.
    // Dipanggil ulang lewat popup offline (Try again) kalau backend tidak jalan.
    fun loadClaimCode() {
        val patient = _uiState.value.patient ?: return
        if (patient.backendId == null || BackendApi.useDummy || BackendApi.token == null) {
            return
        }

        viewModelScope.launch {
            try {
                val code = BackendApi.getCode(patient.backendId!!)
                _uiState.update { it.copy(claimCode = code) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: IOException) {
                BackendApi.offline.value = true
            } catch (exception: Exception) {
                // pasien belum punya kode di backend, dialog tetap bisa dibuka
            }
        }
    }

    class Factory(
        private val patientId: String,
        private val repository: PatientRepository
    ) : ViewModelProvider.Factory {

        override fun <T : ViewModel> create(
            modelClass: Class<T>
        ): T {
            require(
                modelClass.isAssignableFrom(
                    PatientDetailViewModel::class.java
                )
            )

            @Suppress("UNCHECKED_CAST")
            return PatientDetailViewModel(patientId, repository) as T
        }
    }
}
