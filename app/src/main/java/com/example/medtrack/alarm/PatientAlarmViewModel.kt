package com.example.medtrack.alarm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.local.MedTrackDatabase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PatientAlarmUiState(
    val medicineTitle: String = "",
    val activeIds: List<String> = emptyList(),
    val isStillRinging: Boolean = true,
    val shouldFinish: Boolean = false,
    val isSnoozing: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PatientAlarmViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val database: MedTrackDatabase,
    private val patientAlarmCoordinator: PatientAlarmCoordinator
) : ViewModel() {

    private val _uiState = MutableStateFlow(PatientAlarmUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.sessionState
                .flatMapLatest { session ->
                    val user = (session as? AuthSession.SignedIn)?.user
                    if (user?.role == UserRole.PATIENT) {
                        database.integrationDao().observeRinging(user.id)
                    } else {
                        flowOf(emptyList())
                    }
                }
                .collectLatest { rows ->
                    if (rows.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isStillRinging = false,
                                shouldFinish = true
                            )
                        }
                        return@collectLatest
                    }

                    val activeIds = rows.map { it.id }
                    val scheduleIds = rows.map { it.scheduleId }.distinct()
                    val resolved = withContext(Dispatchers.IO) {
                        val dao = database.integrationDao()
                        scheduleIds.mapNotNull { scheduleId ->
                            dao.schedule(scheduleId)?.let { schedule ->
                                val name = schedule.medicineName.trim()
                                val dose = schedule.dose.trim()
                                when {
                                    name.isNotEmpty() && dose.isNotEmpty() -> "$name $dose"
                                    name.isNotEmpty() -> name
                                    else -> null
                                }
                            }
                        }.joinToString(", ")
                    }

                    _uiState.update { current ->
                        current.copy(
                            medicineTitle = resolved.ifBlank { current.medicineTitle },
                            activeIds = activeIds,
                            isStillRinging = true,
                            shouldFinish = false
                        )
                    }
                }
        }
    }

    fun applyInitialExtras(label: String, ids: List<String>) {
        _uiState.update { current ->
            current.copy(
                medicineTitle = label.ifBlank { current.medicineTitle },
                activeIds = if (ids.isNotEmpty()) ids else current.activeIds
            )
        }
    }

    fun snooze(onComplete: () -> Unit) {
        val current = _uiState.value
        if (current.isSnoozing) return
        val ids = current.activeIds.toSet()

        _uiState.update {
            it.copy(
                isSnoozing = true,
                isStillRinging = false
            )
        }

        viewModelScope.launch {
            try {
                patientAlarmCoordinator.snooze(ids)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
            } finally {
                onComplete()
            }
        }
    }
}
