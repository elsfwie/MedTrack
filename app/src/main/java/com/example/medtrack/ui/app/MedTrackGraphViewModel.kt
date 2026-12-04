package com.example.medtrack.ui.app

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.UserRole
import com.example.medtrack.reminder.platform.ReminderOpenRequest
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.ReminderRepository
import com.example.medtrack.repository.SharingRepository
import com.example.medtrack.ui.screens.notifications.ConnectionRequestNotification
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MedTrackGraphUiState(
    val incomingConnectionCount: Int = 0,
    val unseenAcceptedCount: Int = 0
) {
    val hasNotificationBadge: Boolean
        get() = incomingConnectionCount > 0 || unseenAcceptedCount > 0
}

@HiltViewModel
class MedTrackGraphViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val sharingRepository: SharingRepository,
    private val reminderRepository: ReminderRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val notifPrefs = context.getSharedPreferences(
        "caregiver_popup_notif_seen",
        Context.MODE_PRIVATE
    )
    private val unseenAcceptedIds = mutableSetOf<String>()
    private var trackedCaregiverId: String? = null

    private val _uiState = MutableStateFlow(MedTrackGraphUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.currentUser
                .collectLatest { user ->
                    if (user == null || user.role != UserRole.CAREGIVER) {
                        trackedCaregiverId = null
                        unseenAcceptedIds.clear()
                        _uiState.value = MedTrackGraphUiState()
                        return@collectLatest
                    }

                    if (trackedCaregiverId != user.id) {
                        trackedCaregiverId = user.id
                        unseenAcceptedIds.clear()
                        _uiState.value = MedTrackGraphUiState()
                    }

                    val incomingKey = "notified_incoming_${user.id}"
                    val acceptedKey = "notified_accepted_${user.id}"
                    val acceptedBaselineKey = "accepted_baseline_${user.id}"

                    while (true) {
                        try {
                            if (!BackendApi.useDummy && !BackendApi.token.isNullOrBlank()) {
                                val connections = sharingRepository.getConnections()
                                val incomingCount = connections.received.size

                                val notifiedIncoming =
                                    notifPrefs.getStringSet(incomingKey, emptySet())
                                        ?.toMutableSet()
                                        ?: mutableSetOf()
                                val newIncoming = connections.received.filter {
                                    it.connectionId !in notifiedIncoming
                                }
                                if (newIncoming.isNotEmpty()) {
                                    newIncoming.forEach { request ->
                                        notifiedIncoming += request.connectionId
                                        ConnectionRequestNotification.show(
                                            context = context,
                                            connectionId = request.connectionId,
                                            caregiverName = request.name
                                        )
                                    }
                                    notifPrefs.edit()
                                        .putStringSet(incomingKey, notifiedIncoming)
                                        .apply()
                                }

                                val outgoingAccepted =
                                    connections.connected.filter { !it.isIncoming }
                                val notifiedAccepted =
                                    notifPrefs.getStringSet(acceptedKey, emptySet())
                                        ?.toMutableSet()
                                        ?: mutableSetOf()
                                val hasAcceptedBaseline =
                                    notifPrefs.getBoolean(acceptedBaselineKey, false)
                                if (!hasAcceptedBaseline) {
                                    notifiedAccepted.addAll(
                                        outgoingAccepted.map { it.connectionId }
                                    )
                                    notifPrefs.edit()
                                        .putStringSet(acceptedKey, notifiedAccepted)
                                        .putBoolean(acceptedBaselineKey, true)
                                        .apply()
                                } else {
                                    val newAccepted = outgoingAccepted.filter {
                                        it.connectionId !in notifiedAccepted
                                    }
                                    if (newAccepted.isNotEmpty()) {
                                        newAccepted.forEach { accepted ->
                                            notifiedAccepted += accepted.connectionId
                                            unseenAcceptedIds += accepted.connectionId
                                            ConnectionRequestNotification.showAccepted(
                                                context = context,
                                                connectionId = accepted.connectionId,
                                                caregiverName = accepted.name
                                            )
                                        }
                                        notifPrefs.edit()
                                            .putStringSet(acceptedKey, notifiedAccepted)
                                            .apply()
                                    }
                                }

                                _uiState.update {
                                    it.copy(
                                        incomingConnectionCount = incomingCount,
                                        unseenAcceptedCount = unseenAcceptedIds.size
                                    )
                                }
                            }
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (_: Exception) {
                            // abaikan sementara saat polling
                        }
                        delay(10_000L)
                    }
                }
        }
    }

    fun markAcceptedNotificationsSeen() {
        unseenAcceptedIds.clear()
        _uiState.update { it.copy(unseenAcceptedCount = 0) }
    }

    fun handleReminderOpen(
        request: ReminderOpenRequest,
        onValidTargetRole: (UserRole) -> Unit,
        onConsumed: () -> Unit
    ) {
        val user = authRepository.currentUser.value ?: return
        viewModelScope.launch {
            try {
                if (request.key.ownerId != user.id) {
                    return@launch
                }

                val candidate = reminderRepository.getReminder(request.key.scheduleId)
                val isValidOccurrence = candidate != null &&
                    candidate.key.ownerId == user.id &&
                    (request.triggerAtMillis <= 0L ||
                        candidate.triggerAtMillis == request.triggerAtMillis)

                if (isValidOccurrence) {
                    onValidTargetRole(user.role)
                }
            } finally {
                onConsumed()
            }
        }
    }
}
