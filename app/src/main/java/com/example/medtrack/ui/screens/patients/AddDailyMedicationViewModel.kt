package com.example.medtrack.ui.screens.patients

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.repository.ManagedMedicationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class AddDailyMedicationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ManagedMedicationRepository
) : ViewModel() {

    private val patientId: String =
        checkNotNull(savedStateHandle["patientId"])
    private val mutableState = MutableStateFlow(AddDailyMedicationState())
    val state = mutableState.asStateFlow()

    fun save(name: String, dose: String, times: List<String>) {
        if (mutableState.value.saving || mutableState.value.saved) return

        mutableState.value = AddDailyMedicationState(saving = true)

        viewModelScope.launch {
            try {
                repository.create(
                    patientId = patientId,
                    name = name,
                    dose = dose,
                    times = times
                )
                mutableState.value = AddDailyMedicationState(saved = true)
            } catch (exception: CancellationException) {
                mutableState.value = AddDailyMedicationState()
                throw exception
            } catch (exception: Exception) {
                val message = when (exception) {
                    is IOException ->
                        "Koneksi terputus. Periksa daftar jadwal sebelum mencoba lagi."

                    is IllegalArgumentException,
                    is IllegalStateException -> exception.message

                    else -> null
                }

                mutableState.value = AddDailyMedicationState(
                    error = message ?: "Jadwal gagal disimpan."
                )
            }
        }
    }
}