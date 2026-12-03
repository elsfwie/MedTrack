package com.example.medtrack.ui.screens.shared

import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionLists

enum class SharingTab(val label: String) {
    CAREGIVER("Caregiver"),
    PATIENT("Patients")
}

data class SharingUiState(
    val selectedTab: SharingTab = SharingTab.CAREGIVER,
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val isSearching: Boolean = false,
    val isActionRunning: Boolean = false,
    val errorMessage: String? = null,
    val searchResults: List<CaregiverSearchResult> = emptyList(),
    val connections: ConnectionLists = ConnectionLists(),
    val acceptedIncomingHistory: List<CaregiverConnection> = emptyList(),
    val acceptedOutgoingHistory: List<CaregiverConnection> = emptyList(),
    val declinedRequests: List<CaregiverConnection> = emptyList(),
    val patients: List<AccessiblePatient> = emptyList()
) {
    val connectedCaregivers get() = connections.connected
    val connectionRequests get() = connections.received // nunggu Accept / Decline
    val acceptedConnectionNotifications get() = acceptedIncomingHistory
    val acceptedOutgoingNotifications get() = acceptedOutgoingHistory
    val pendingSentRequests get() = connections.sent // yang kamu kirim, lagi Pending

    val isCaregiverTabEmpty: Boolean
        get() = connections.connected.isEmpty() &&
                connections.received.isEmpty() &&
                connections.sent.isEmpty()

    val isPatientTabEmpty: Boolean
        get() = patients.isEmpty()
}