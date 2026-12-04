package com.example.medtrack.ui.screens.home

import android.widget.Toast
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
import com.example.medtrack.repository.PatientAuthApi
import com.example.medtrack.repository.PatientMedicationAccessDenied
import com.example.medtrack.repository.PatientRepository
import com.example.medtrack.repository.SharingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val sharingRepository: SharingRepository,
    @ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val statusPreferences =
        context.getSharedPreferences("caregiver_dashboard_status", Context.MODE_PRIVATE)

    // sumber jadwal pasien
    private val alarmSchedules =
        (context.applicationContext as MedTrackApplication).patientAlarmSchedules

    private val patientDeviceId =
        (context.applicationContext as MedTrackApplication).patientDeviceId

    private val selectedEpochDay = savedStateHandle.getStateFlow(
        "selected_epoch_day",
        LocalDate.now().toEpochDay()
    )

    private val statusOverrides =
        MutableStateFlow<Map<String, MedicationIntakeStatus>>(emptyMap())

    private val optimisticStatuses =
        MutableStateFlow<Map<String, MedicationIntakeStatus>>(emptyMap())

    private val pendingWriteTokens = mutableMapOf<String, Long>()
    private var nextWriteToken = 0L

    private val statusWriteMutex = Mutex()

    val uiState: StateFlow<DashboardUiState> =
        combine(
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
            },
            optimisticStatuses
        ) { state, optimistic ->
            if (optimistic.isEmpty()) {
                state
            } else {
                state.copy(
                    medications = state.medications.map { med ->
                        optimistic[optimisticKey(state.date, med.id)]
                            ?.let { med.copy(status = it.apiValue()) }
                            ?: med
                    },
                    caregiverSchedules = state.caregiverSchedules.map { item ->
                        optimistic[optimisticKey(state.date, item.id)]
                            ?.let { item.copy(status = it) }
                            ?: item
                    }
                )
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
        BackendApi.dataVersion.flatMapLatest {
            flow {
                if (uiState.value.date != date || uiState.value.medications.isEmpty()) {
                    emit(DashboardUiState(date = date))
                }
                while (true) {
                    try {
                        // status asli per tanggal
                        val medications = if (date == LocalDate.now()) {
                            alarmSchedules.refresh(user)
                        } else {
                            PatientAuthApi.getMyMedications(
                                patientId = user.id,
                                deviceId = patientDeviceId,
                                date = date
                            )
                        }
                        clearSettledOptimistic(date)
                        emit(
                            DashboardUiState(
                                date = date,
                                isLoading = false,
                                medications = medications
                            )
                        )
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: PatientMedicationAccessDenied) {
                        // hp diganti, logout otomatis
                        Toast.makeText(
                            context,
                            "Perangkat tidak dikenali. Minta kode baru dari caregiver.",
                            Toast.LENGTH_LONG
                        ).show()
                        authRepository.logout()
                        return@flow
                    } catch (_: Exception) {
                        emit(
                            DashboardUiState(
                                date = date,
                                isLoading = false,
                                error = "Unable to load data"
                            )
                        )
                    }
                    delay(DASHBOARD_REFRESH_INTERVAL_MILLIS)
                }
            }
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
            patientsFlow,
            BackendApi.dataVersion
        ) { localSchedules, overrides, patients, _ ->
            Triple(localSchedules, overrides, patients)
        }.flatMapLatest { (localSchedules, overrides, patients) ->
            flow {
                if (uiState.value.date != date || uiState.value.caregiverSchedules.isEmpty()) {
                    emit(DashboardUiState(date = date, isLoading = true))
                }
                while (true) {
                    try {
                        val useBackendSchedules =
                            !BackendApi.useDummy && !BackendApi.token.isNullOrBlank()
                        val rawItems = if (useBackendSchedules) {
                            fetchBackendSchedules(patients, date)
                        } else {
                            mapLocalSchedules(user, localSchedules, patients)
                        }

                        val resolvedItems = rawItems
                            .map { item ->
                                if (useBackendSchedules) {
                                    if (date == LocalDate.now()) {
                                        item
                                    } else {
                                        item.copy(status = MedicationIntakeStatus.PENDING)
                                    }
                                } else {
                                    val key = statusKey(user.id, date, item.id)
                                    val persisted = overrides[key] ?: readPersistedStatus(key)
                                    if (persisted != null) item.copy(status = persisted) else item
                                }
                            }
                            .sortedWith(
                                compareBy<CaregiverScheduleItem> { parseTimeOrMax(it.time) }
                                    .thenBy { it.patientName }
                            )

                        if (date == LocalDate.now()) {
                            syncCaregiverOfflineReminders(user, resolvedItems)
                        }

                        clearSettledOptimistic(date)
                        emit(
                            DashboardUiState(
                                date = date,
                                isLoading = false,
                                caregiverSchedules = resolvedItems
                            )
                        )
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        emit(
                            DashboardUiState(
                                date = date,
                                isLoading = false,
                                error = "Unable to load schedules"
                            )
                        )
                    }

                    delay(DASHBOARD_REFRESH_INTERVAL_MILLIS)
                }
            }
        }
    }

    private suspend fun fetchBackendSchedules(
        patients: List<com.example.medtrack.model.Patient>,
        date: LocalDate
    ): List<CaregiverScheduleItem> {
        val sharedPatients = runCatching {
            sharingRepository.getAccessiblePatients()
                .filter { !it.sharedBy.isNullOrBlank() && it.sharedBy != "null" }
        }.onFailure { exception ->
            if (exception is CancellationException) throw exception
        }.getOrDefault(emptyList())

        val allAccessiblePatients = (
            patients.map { it.id to it.name } +
                sharedPatients.map { it.id to it.name }
            ).distinctBy { it.first }

        val backendItems = mutableListOf<CaregiverScheduleItem>()
        for ((patientId, patientName) in allAccessiblePatients) {
            try {
                val meds = BackendApi.getMedications(patientId, date)
                for (element in meds) {
                    val obj = element.jsonObject
                    val medId = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    val medName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val dosage = obj["dosage"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val time = obj["time"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val status = statusFromString(
                        obj["status_today"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                    backendItems.add(
                        CaregiverScheduleItem(
                            id = medId,
                            patientId = patientId,
                            patientName = patientName,
                            medicineName = medName,
                            dose = dosage,
                            time = normalizeTime(time),
                            status = status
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
        targetStatus: MedicationIntakeStatus,
        onError: (String) -> Unit = {}
    ): MedicationIntakeStatus {
        val date = uiState.value.date
        val user = authRepository.currentUser.value ?: return item.status
        if (user.role != UserRole.CAREGIVER) return item.status
        if (date != LocalDate.now()) return item.status

        val optKey = optimisticKey(date, item.id)
        val effectiveStatus = optimisticStatuses.value[optKey] ?: item.status
        if (targetStatus == MedicationIntakeStatus.PENDING || effectiveStatus == targetStatus) {
            return effectiveStatus
        }
        // Status sudah ditentukan (taken / skipped) dan tidak boleh diubah lagi.
        if (effectiveStatus != MedicationIntakeStatus.PENDING) return effectiveStatus

        val userId = user.id
        val key = statusKey(userId, date, item.id)
        val useBackendSchedules = !BackendApi.useDummy && !BackendApi.token.isNullOrBlank()
        if (useBackendSchedules) {
            val token = ++nextWriteToken
            pendingWriteTokens[optKey] = token
            optimisticStatuses.update { it + (optKey to targetStatus) }

            viewModelScope.launch {
                try {
                    statusWriteMutex.withLock {
                        BackendApi.logMedicationStatus(
                            patientId = item.patientId,
                            medicationId = item.id,
                            status = targetStatus.apiValue(),
                            logDate = date
                        )
                    }
                    if (pendingWriteTokens[optKey] == token) {
                        pendingWriteTokens.remove(optKey)
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    if (pendingWriteTokens[optKey] == token) {
                        pendingWriteTokens.remove(optKey)
                        optimisticStatuses.update { it - optKey }
                    }
                    onError(exception.message ?: "Unable to update medication status.")
                }
            }
        } else {
            statusPreferences.edit().putString(key, targetStatus.name).apply()
            statusOverrides.update { current -> current + (key to targetStatus) }
        }
        return targetStatus
    }

    fun markPatientScheduleStatus(
        medication: MedicationSchedule,
        targetStatus: MedicationIntakeStatus,
        onError: (String) -> Unit = {}
    ) {
        val user = authRepository.currentUser.value ?: return
        val date = uiState.value.date
        if (user.role != UserRole.PATIENT || date != LocalDate.now()) return
        if (targetStatus == MedicationIntakeStatus.PENDING) return

        val optKey = optimisticKey(date, medication.id)
        val effectiveStatus =
            optimisticStatuses.value[optKey] ?: statusFromString(medication.status)
        if (effectiveStatus == targetStatus) return
        // Status sudah ditentukan (taken / skipped) dan tidak boleh diubah lagi.
        if (effectiveStatus != MedicationIntakeStatus.PENDING) return

        val token = ++nextWriteToken
        pendingWriteTokens[optKey] = token
        optimisticStatuses.update { it + (optKey to targetStatus) }

        viewModelScope.launch {
            val app = context.applicationContext as MedTrackApplication
            // Langsung hentikan alarm/snooze untuk jadwal ini saat pasien menekan centang atau silang
            runCatching {
                app.patientAlarmCoordinator.resolveSchedule(user.id, medication.id)
            }
            try {
                val patientDeviceId = app.patientDeviceId
                statusWriteMutex.withLock {
                    PatientAuthApi.logMedicationStatus(
                        patientId = user.id,
                        deviceId = patientDeviceId,
                        medicationId = medication.id,
                        status = targetStatus.apiValue()
                    )
                }
                if (pendingWriteTokens[optKey] == token) {
                    pendingWriteTokens.remove(optKey)
                }
                BackendApi.dataVersion.value += 1
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (pendingWriteTokens[optKey] == token) {
                    pendingWriteTokens.remove(optKey)
                    optimisticStatuses.update { it - optKey }
                }
                onError(exception.message ?: "Gagal memperbarui status obat.")
            }
        }
    }

    private suspend fun syncCaregiverOfflineReminders(
        user: AuthUser,
        items: List<CaregiverScheduleItem>
    ) {
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val desired = buildList {
            for (item in items) {
                val time = item.time.trim()
                if (!time.matches(Regex("\\d{2}:\\d{2}"))) continue
                val label = "${item.patientName} - ${item.medicineName}"
                val todayStatus = when (item.status) {
                    MedicationIntakeStatus.PENDING -> "Pending"
                    MedicationIntakeStatus.TAKEN -> "Taken"
                    MedicationIntakeStatus.SKIPPED -> "Skipped"
                }
                add(
                    MedicationSchedule(
                        ownerId = user.id,
                        id = "cg_${today}_${item.id}",
                        date = today.toString(),
                        medicineName = label,
                        dose = item.dose,
                        time = time,
                        status = todayStatus
                    )
                )
                add(
                    MedicationSchedule(
                        ownerId = user.id,
                        id = "cg_${tomorrow}_${item.id}",
                        date = tomorrow.toString(),
                        medicineName = label,
                        dose = item.dose,
                        time = time,
                        status = "Pending"
                    )
                )
            }
        }
        runCatching {
            repository.syncCaregiverReminders(user, desired)
        }.onFailure { exception ->
            if (exception is CancellationException) throw exception
        }
    }

    private fun optimisticKey(date: LocalDate, medicationId: String): String =
        "${date}_$medicationId"

    private fun clearSettledOptimistic(date: LocalDate) {
        val prefix = "${date}_"
        optimisticStatuses.update { current ->
            current.filterKeys { key ->
                !key.startsWith(prefix) || key in pendingWriteTokens
            }
        }
    }

    private fun MedicationIntakeStatus.apiValue(): String = when (this) {
        MedicationIntakeStatus.TAKEN -> "taken"
        MedicationIntakeStatus.SKIPPED -> "skipped"
        MedicationIntakeStatus.PENDING -> error("Pending is not a medication log status.")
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

    private companion object {
        const val DASHBOARD_REFRESH_INTERVAL_MILLIS = 5_000L
    }
}