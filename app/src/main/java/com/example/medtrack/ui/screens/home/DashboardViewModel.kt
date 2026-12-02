package com.example.medtrack.ui.screens.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.LocalDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

data class DashboardUiState(
    val date: LocalDate = LocalDate.now(),
    val isLoading: Boolean = true,
    val medications: List<MedicationSchedule> = emptyList(),
    val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val repository: LocalDataRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val selectedEpochDay = savedStateHandle.getStateFlow(
        "selected_epoch_day",
        LocalDate.now().toEpochDay()
    )

    val uiState: StateFlow<DashboardUiState> =
        combine(authRepository.currentUser, selectedEpochDay) { user, epochDay ->
            user to LocalDate.ofEpochDay(epochDay)
        }.flatMapLatest { (user, date) ->
            if (user == null) {
                flowOf(
                    DashboardUiState(
                        date = date,
                        isLoading = false,
                        medications = emptyList()
                    )
                )
            } else {
                repository.observeSchedules(user, date)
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