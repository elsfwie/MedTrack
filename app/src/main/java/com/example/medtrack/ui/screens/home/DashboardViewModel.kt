package com.example.medtrack.ui.screens.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.repository.LocalDataRepository
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

data class DashboardUiState(
    val date: LocalDate = LocalDate.now(),
    val isLoading: Boolean = true,
    val medications: List<MedicationSchedule> = emptyList(),
    val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val user: AuthUser,
    private val repository: LocalDataRepository,
    private val savedStateHandle: SavedStateHandle,
    private val remoteSchedules: Flow<List<MedicationSchedule>>? = null
) : ViewModel() {

    private val selectedEpochDay = savedStateHandle.getStateFlow(
        "selected_epoch_day",
        LocalDate.now().toEpochDay()
    )

    val uiState: StateFlow<DashboardUiState> =
        selectedEpochDay.flatMapLatest { epochDay ->
            val date = LocalDate.ofEpochDay(epochDay)
            val schedules = remoteSchedules
                ?: repository.observeSchedules(user, date)

            schedules
                .map { medications ->
                    DashboardUiState(
                        date = date,
                        isLoading = false,
                        medications = medications
                    )
                }
                .onStart {
                    emit(DashboardUiState(date = date))
                }
                .catch { exception ->
                    if (exception is CancellationException) {
                        throw exception
                    }

                    emit(
                        DashboardUiState(
                            date = date,
                            isLoading = false,
                            error = "Unable to load data"
                        )
                    )
                }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardUiState(
                date = LocalDate.ofEpochDay(selectedEpochDay.value)
            )
        )

    fun selectDate(date: LocalDate) {
        savedStateHandle["selected_epoch_day"] = date.toEpochDay()
    }
}