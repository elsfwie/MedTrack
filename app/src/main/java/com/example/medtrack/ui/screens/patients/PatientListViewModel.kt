package com.example.medtrack.ui.screens.patients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.repository.SharingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
data class PatientListUiState @Inject constructor(
    val loading: Boolean = true,
    val patients: List<PatientListItem> = emptyList(),
    val sharedPatients: List<PatientListItem> = emptyList(),
    val error: String? = null
)

class PatientListViewModel(
    private val repository: PatientRepository,
    private val sharingRepository: SharingRepository
) : ViewModel() {

    private val sharedPatients =
        MutableStateFlow<List<PatientListItem>>(emptyList())

    private val isLoadingShared = MutableStateFlow(true)
    private val errorMessage = MutableStateFlow<String?>(null)

    private val ownPatients = repository.observePatients()
        .map { patients ->
            patients.map { it.toPatientListItem() }
        }

    val uiState = combine(
        ownPatients,
        sharedPatients,
        isLoadingShared,
        errorMessage
    ) { own, shared, loading, error ->
        PatientListUiState(
            loading = loading,
            patients = own,
            sharedPatients = shared,
            error = error
        )
    }.catch { exception ->
        if (exception is CancellationException) {
            throw exception
        }

        emit(
            PatientListUiState(
                loading = false,
                error = "Gagal membaca data pasien."
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PatientListUiState()
    )

    init {
        refreshSharedPatients()

        // Pasien dibuat/dihapus di backend -> daftar otomatis memuat ulang.
        viewModelScope.launch {
            BackendApi.dataVersion.collect {
                refreshSharedPatients()
            }
        }

        // polling, supaya perubahan dari luar HP ini ikut muncul
        viewModelScope.launch {
            while (true) {
                delay(10_000)
                refreshSharedPatients(silent = true)
            }
        }
    }

    fun refreshSharedPatients(silent: Boolean = false) {
        viewModelScope.launch {
            // polling jangan munculkan spinner/error
            if (!silent) {
                isLoadingShared.value = true
                errorMessage.value = null
            }

            try {
                // Hanya pasien milik caregiver lain; pasien sendiri lewat repository.
                sharedPatients.value = sharingRepository
                    .getAccessiblePatients()
                    .filter { it.sharedBy != null }
                    .map { it.toPatientListItem() }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (!silent) {
                    errorMessage.value =
                        "Gagal memuat pasien yang dibagikan."
                }
            } finally {
                isLoadingShared.value = false
            }
        }
    }

    fun deletePatients(patientIds: Set<String>) {
        viewModelScope.launch {
            patientIds.forEach { patientId ->
                repository.deletePatient(patientId)
            }
        }
    }

    class Factory(
        private val repository: PatientRepository,
        private val sharingRepository: SharingRepository
    ) : ViewModelProvider.Factory {

        override fun <T : ViewModel> create(
            modelClass: Class<T>
        ): T {
            require(
                modelClass.isAssignableFrom(
                    PatientListViewModel::class.java
                )
            )

            @Suppress("UNCHECKED_CAST")
            return PatientListViewModel(
                repository = repository,
                sharingRepository = sharingRepository
            ) as T
        }
    }
}