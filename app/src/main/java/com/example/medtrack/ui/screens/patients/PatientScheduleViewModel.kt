package com.example.medtrack.ui.screens.patients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.PatientSchedule
import com.example.medtrack.model.PatientScheduleDraft
import com.example.medtrack.repository.PatientScheduleRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PatientScheduleUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val schedules: List<PatientSchedule> = emptyList(),
    val error: String? = null
)

class PatientScheduleViewModel(
    private val patientId: String,
    private val repository: PatientScheduleRepository
) : ViewModel() {

    private val state =
        MutableStateFlow(PatientScheduleUiState())

    val uiState =
        state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.observeSchedules(patientId)
                    .collect { items ->
                        state.update {
                            it.copy(
                                loading = false,
                                schedules = items
                            )
                        }
                    }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                state.update {
                    it.copy(
                        loading = false,
                        error = exception.message
                            ?: "Gagal memuat jadwal."
                    )
                }
            }
        }
    }

    fun save(
        draft: PatientScheduleDraft,
        scheduleId: String? = null
    ) = action {
        if (scheduleId == null) {
            repository.create(
                patientId,
                draft
            )
        } else {
            repository.update(
                scheduleId,
                draft
            )
        }
    }

    fun delete(
        scheduleId: String
    ) = action {
        repository.delete(scheduleId)
    }

    private fun action(
        block: suspend () -> Unit
    ) {
        if (state.value.saving) {
            return
        }

        viewModelScope.launch {
            state.update {
                it.copy(
                    saving = true,
                    error = null
                )
            }

            try {
                block()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                state.update {
                    it.copy(
                        error = exception.message
                            ?: "Operasi gagal."
                    )
                }
            } finally {
                state.update {
                    it.copy(saving = false)
                }
            }
        }
    }
}