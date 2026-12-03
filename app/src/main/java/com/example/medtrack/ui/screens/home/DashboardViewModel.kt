package com.example.medtrack.ui.screens.home

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserRole
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.repository.PatientRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

enum class MedicationIntakeStatus {
    PENDING,
    TAKEN,
    SKIPPED
}

data class CaregiverScheduleItem(
    val id: String,
    val patientId: String,
    val patientName: String,
    val medicineName: String,
    val dose: String,
    val time: String,
    val status: MedicationIntakeStatus = MedicationIntakeStatus.PENDING
)

data class DashboardUiState(
    val date: LocalDate = LocalDate.now(),
    val isLoading: Boolean = true,
    val medications: List<MedicationSchedule> = emptyList(),
    val caregiverSchedules: List<CaregiverScheduleItem> = emptyList(),
    val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val repository: LocalDataRepository,
    private val patientRepository: PatientRepository,
    @ApplicationContext context: Context,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val statusPreferences =
        context.getSharedPreferences("caregiver_dashboard_status", Context.MODE_PRIVATE)

    // sumber jadwal pasien
    private val alarmSchedules =
        (context.applicationContext as MedTrackApplication).patientAlarmSchedules

    private val selectedEpochDay = savedStateHandle.getStateFlow(
        "selected_epoch_day",
        LocalDate.now().toEpochDay()
    )

    private val statusOverrides =
        MutableStateFlow<Map<String, MedicationIntakeStatus>>(emptyMap())

    val uiState: StateFlow<DashboardUiState> =
        combine(authRepository.currentUser, selectedEpochDay) { user, epochDay ->
            user to LocalDate.ofEpochDay(epochDay)
        }.flatMapLatest { (user, date) ->
            when {
                user == null -> flowOf(
                    DashboardUiState(date = date, isLoading = false)
                )

                user.role == UserRole.CAREGIVER ->
                    observeCaregiverDashboard(user, date)

                else -> observePatientDashboard(user, date)
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardUiState(
                date = LocalDate.ofEpochDay(selectedEpochDay.value)
            )
        )

    private fun observePatientDashboard(
        user: AuthUser,
        date: LocalDate
    ): Flow<DashboardUiState> =
        // pasien: jadwal dari backend
        BackendApi.dataVersion
            .flatMapLatest {
                flow { emit(alarmSchedules.refresh(user)) }
            }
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

    private fun observeCaregiverDashboard(
        user: AuthUser,
        date: LocalDate
    ): Flow<DashboardUiState> {
        val patientsFlow = patientRepository.observePatients()
        val localSchedulesFlow = repository.observeSchedules(user, date)

        return combine(
            localSchedulesFlow,
            statusOverrides,
            patientsFlow
        ) { localSchedules, overrides, patients ->
            Triple(localSchedules, overrides, patients)
        }.flatMapLatest { (localSchedules, overrides, patients) ->
            flow {
                val rawItems = if (!BackendApi.useDummy && !BackendApi.token.isNullOrBlank()) {
                    fetchBackendSchedules(patients)
                } else {
                    mapLocalSchedules(user, localSchedules, patients)
                }

                val resolvedItems = rawItems
                    .map { item ->
                        val key = statusKey(user.id, date, item.id)
                        val persisted = overrides[key] ?: readPersistedStatus(key)
                        if (persisted != null) item.copy(status = persisted) else item
                    }
                    .sortedWith(
                        compareBy<CaregiverScheduleItem> { parseTimeOrMax(it.time) }
                            .thenBy { it.patientName }
                    )

                emit(
                    DashboardUiState(
                        date = date,
                        isLoading = false,
                        caregiverSchedules = resolvedItems
                    )
                )
            }.onStart {
                emit(DashboardUiState(date = date, isLoading = true))
            }.catch { exception ->
                if (exception is CancellationException) {
                    throw exception
                }
                emit(
                    DashboardUiState(
                        date = date,
                        isLoading = false,
                        error = "Unable to load schedules"
                    )
                )
            }
        }
    }

    private suspend fun fetchBackendSchedules(
        patients: List<com.example.medtrack.model.Patient>
    ): List<CaregiverScheduleItem> {
        val backendItems = mutableListOf<CaregiverScheduleItem>()
        for (patient in patients) {
            try {
                val meds = BackendApi.getMedications(patient.id)
                for (element in meds) {
                    val obj = element.jsonObject
                    val medId = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    val medName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val dosage = obj["dosage"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val time = obj["time"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    backendItems.add(
                        CaregiverScheduleItem(
                            id = medId,
                            patientId = patient.id,
                            patientName = patient.name,
                            medicineName = medName,
                            dose = dosage,
                            time = normalizeTime(time)
                        )
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Ignore individual patient fetch error so other patients still render.
            }
        }
        return backendItems
    }

    private fun mapLocalSchedules(
        user: AuthUser,
        localSchedules: List<MedicationSchedule>,
        patients: List<com.example.medtrack.model.Patient>
    ): List<CaregiverScheduleItem> =
        localSchedules.mapIndexed { index, schedule ->
            val fallbackPatient =
                patients.getOrNull(index % patients.size.coerceAtLeast(1))
            CaregiverScheduleItem(
                id = schedule.id,
                patientId = fallbackPatient?.id ?: user.id,
                patientName = fallbackPatient?.name ?: "Patient",
                medicineName = schedule.medicineName,
                dose = schedule.dose,
                time = normalizeTime(schedule.time),
                status = statusFromString(schedule.status)
            )
        }

    fun selectDate(date: LocalDate) {
        savedStateHandle["selected_epoch_day"] = date.toEpochDay()
    }

    fun markScheduleStatus(
        item: CaregiverScheduleItem,
        targetStatus: MedicationIntakeStatus
    ): MedicationIntakeStatus {
        val date = uiState.value.date
        val newStatus = if (item.status == targetStatus) {
            MedicationIntakeStatus.PENDING
        } else {
            targetStatus
        }

        val userId = authRepository.currentUser.value?.id ?: return newStatus
        val key = statusKey(userId, date, item.id)
        statusPreferences.edit().putString(key, newStatus.name).apply()
        statusOverrides.update { current ->
            current + (key to newStatus)
        }
        return newStatus
    }

    private fun statusKey(
        userId: String,
        date: LocalDate,
        scheduleId: String
    ): String = "status_${userId}_${date}_$scheduleId"

    private fun readPersistedStatus(key: String): MedicationIntakeStatus? {
        val raw = statusPreferences.getString(key, null) ?: return null
        return runCatching { MedicationIntakeStatus.valueOf(raw) }.getOrNull()
    }

    private fun statusFromString(raw: String): MedicationIntakeStatus =
        when (raw.trim().lowercase()) {
            "taken", "done", "completed" -> MedicationIntakeStatus.TAKEN
            "skipped", "not", "missed" -> MedicationIntakeStatus.SKIPPED
            else -> MedicationIntakeStatus.PENDING
        }

    private fun normalizeTime(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "--:--"
        return runCatching {
            val parsed = when {
                trimmed.length >= 8 -> LocalTime.parse(trimmed.substring(0, 8))
                trimmed.length == 5 -> LocalTime.parse(trimmed)
                trimmed.length == 4 && trimmed.contains(":") -> LocalTime.parse("0$trimmed")
                else -> LocalTime.parse(trimmed)
            }
            parsed.format(DateTimeFormatter.ofPattern("HH:mm"))
        }.getOrDefault(trimmed)
    }

    private fun parseTimeOrMax(time: String): LocalTime =
        runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.MAX)
}