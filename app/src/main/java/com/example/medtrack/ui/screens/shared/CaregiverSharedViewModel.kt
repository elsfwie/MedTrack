package com.example.medtrack.ui.screens.shared

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.ConnectionLists
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.SharingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import javax.inject.Inject

@HiltViewModel
class CaregiverSharedViewModel @Inject constructor(
    private val repository: SharingRepository,
    private val authRepository: AuthRepository,
    @ApplicationContext context: Context
) : ViewModel() {

    private val prefs =
        context.getSharedPreferences("caregiver_sharing_notifications", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(SharingUiState())
    val uiState = _uiState.asStateFlow()
    private var searchJob: Job? = null
    private var refreshJob: Job? = null

    init {
        refresh()
        // muat ulang saat data berubah + polling berkala
        viewModelScope.launch {
            BackendApi.dataVersion.drop(1).collect { silentRefresh() }
        }
        viewModelScope.launch {
            while (true) {
                delay(POLL_INTERVAL_MS)
                silentRefresh()
            }
        }
    }

    fun onTabSelected(tab: SharingTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query, errorMessage = null) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _uiState.update { it.copy(isSearching = true) }
            try {
                val results = repository.searchCaregivers(query.trim())
                _uiState.update { it.copy(searchResults = results) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Unable to search caregivers.") }
            } finally {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val data = loadData()
                _uiState.update {
                    it.copy(
                        connections = data.connections,
                        patients = data.patients,
                        acceptedIncomingHistory = data.acceptedIncoming,
                        acceptedOutgoingHistory = data.acceptedOutgoing,
                        declinedRequests = data.declined,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("CaregiverShared", "Unable to load sharing data", e)
                val detail = e.message?.takeIf { it.isNotBlank() }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (detail != null) {
                            "Unable to load sharing data ($detail)"
                        } else {
                            "Unable to load sharing data."
                        }
                    )
                }
            }
        }
    }

    private suspend fun silentRefresh() {
        try {
            val data = loadData()
            _uiState.update {
                it.copy(
                    connections = data.connections,
                    patients = data.patients,
                    acceptedIncomingHistory = data.acceptedIncoming,
                    acceptedOutgoingHistory = data.acceptedOutgoing,
                    declinedRequests = data.declined,
                    isLoading = false,
                    errorMessage = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // abaikan gagal sementara saat polling
        }
    }

    fun sendConnectionRequest(caregiverId: String) {
        performAction { repository.sendConnectionRequest(caregiverId) }
    }

    fun acceptConnectionRequest(connectionId: String) {
        val target = _uiState.value.connectionRequests.firstOrNull { it.connectionId == connectionId }
        performAction {
            repository.acceptConnectionRequest(connectionId)
            sessionAcceptedIds += connectionId
            if (target != null) {
                saveHistoryItem(PREFIX_ACCEPTED_IN, target.copy(isIncoming = true))
            }
        }
    }

    fun declineConnectionRequest(connectionId: String) {
        val target = _uiState.value.connectionRequests.firstOrNull { it.connectionId == connectionId }
        performAction {
            repository.declineConnectionRequest(connectionId)
            if (target != null) {
                saveHistoryItem(PREFIX_DECLINED, target.copy(isIncoming = true))
            }
        }
    }

    fun disconnectConnection(connectionId: String) {
        performAction {
            repository.disconnectConnection(connectionId)
            // Riwayat accepted di halaman Notifications tetap dipertahankan meski sudah disconnect.
        }
    }

    fun disconnect(caregiverId: String) {
        // Cari connectionId dari caregiverId, biar Screen bisa kirim caregiverId aja
        val target = _uiState.value.connections.connected.firstOrNull { it.caregiverId == caregiverId } ?: return
        disconnectConnection(target.connectionId)
    }

    fun sharePatient(patientId: String, caregiverId: String) {
        val isConnected = _uiState.value.connections.connected.any { it.caregiverId == caregiverId }
        if (!isConnected) {
            _uiState.update { it.copy(errorMessage = "Connect with this caregiver first.") }
            return
        }
        performAction { repository.sharePatient(patientId, caregiverId) }
    }

    private fun performAction(action: suspend () -> Unit) {
        if (_uiState.value.isActionRunning) return
        viewModelScope.launch {
            _uiState.update { it.copy(isActionRunning = true, errorMessage = null) }
            try {
                action()
                val data = loadData()
                _uiState.update {
                    it.copy(
                        connections = data.connections,
                        patients = data.patients,
                        acceptedIncomingHistory = data.acceptedIncoming,
                        acceptedOutgoingHistory = data.acceptedOutgoing,
                        declinedRequests = data.declined
                    )
                }
                val query = _uiState.value.searchQuery
                if (query.isNotBlank()) {
                    val results = repository.searchCaregivers(query.trim())
                    _uiState.update { it.copy(searchResults = results) }
                }
                BackendApi.dataVersion.value += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "Unable to complete sharing action.") }
            } finally {
                _uiState.update { it.copy(isActionRunning = false) }
            }
        }
    }

    private suspend fun loadData(): LoadedSharingData =
        coroutineScope {
            val connectionsDeferred = async { repository.getConnections() }
            val patientsDeferred = async {
                runCatching { repository.getAccessiblePatients() }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrDefault(_uiState.value.patients)
            }
            val rawConnections = connectionsDeferred.await()
            val patients = patientsDeferred.await()
            val enrichedConnections = rawConnections.copy(
                connected = rawConnections.connected.map { item ->
                    if (item.isIncoming || item.connectionId in sessionAcceptedIds) {
                        item.copy(isIncoming = true)
                    } else {
                        item
                    }
                }
            )

            // Simpan ke riwayat lokal agar tetap ada di Notification page meski nanti di-disconnect
            val liveAcceptedIn = enrichedConnections.connected.filter { it.isIncoming }
            val liveAcceptedOut = enrichedConnections.connected.filter { !it.isIncoming }
            val acceptedIncoming = mergeAndPersistHistory(PREFIX_ACCEPTED_IN, liveAcceptedIn, isIncoming = true)
            val acceptedOutgoing = mergeAndPersistHistory(PREFIX_ACCEPTED_OUT, liveAcceptedOut, isIncoming = false)
            val pendingIds = enrichedConnections.received.map { it.connectionId }.toSet()
            val declined = readHistory(PREFIX_DECLINED, isIncoming = true)
                .filterNot { it.connectionId in pendingIds }

            LoadedSharingData(
                connections = enrichedConnections,
                patients = patients,
                acceptedIncoming = acceptedIncoming,
                acceptedOutgoing = acceptedOutgoing,
                declined = declined
            )
        }

    private fun prefsKey(prefix: String): String? {
        val userId = authRepository.currentUser.value?.id?.takeIf { it.isNotBlank() } ?: return null
        return "${prefix}_$userId"
    }

    private fun saveHistoryItem(prefix: String, connection: CaregiverConnection) {
        val key = prefsKey(prefix) ?: return
        val existing = readStoredList(key).filterNot { it.connectionId == connection.connectionId }
        val updated = listOf(
            StoredConnection(
                connectionId = connection.connectionId,
                caregiverId = connection.caregiverId,
                name = connection.name,
                email = connection.email
            )
        ) + existing
        prefs.edit().putString(key, encodeStoredList(updated)).apply()
    }

    private fun mergeAndPersistHistory(
        prefix: String,
        liveItems: List<CaregiverConnection>,
        isIncoming: Boolean
    ): List<CaregiverConnection> {
        val key = prefsKey(prefix) ?: return liveItems
        val stored = readStoredList(key)
        val mergedById = LinkedHashMap<String, StoredConnection>()
        // Item live terbaru ditaruh dulu, lalu riwayat lama (termasuk yang sudah disconnected)
        liveItems.forEach { item ->
            mergedById[item.connectionId] = StoredConnection(
                connectionId = item.connectionId,
                caregiverId = item.caregiverId,
                name = item.name,
                email = item.email
            )
        }
        stored.forEach { item ->
            mergedById.putIfAbsent(item.connectionId, item)
        }
        val mergedList = mergedById.values.toList()
        if (mergedList != stored) {
            prefs.edit().putString(key, encodeStoredList(mergedList)).apply()
        }
        return mergedList.map {
            CaregiverConnection(
                connectionId = it.connectionId,
                caregiverId = it.caregiverId,
                name = it.name,
                email = it.email,
                isIncoming = isIncoming
            )
        }
    }

    private fun readHistory(prefix: String, isIncoming: Boolean): List<CaregiverConnection> {
        val key = prefsKey(prefix) ?: return emptyList()
        return readStoredList(key).map {
            CaregiverConnection(
                connectionId = it.connectionId,
                caregiverId = it.caregiverId,
                name = it.name,
                email = it.email,
                isIncoming = isIncoming
            )
        }
    }

    private fun encodeStoredList(items: List<StoredConnection>): String =
        buildJsonArray {
            items.forEach { item ->
                add(
                    buildJsonObject {
                        put("connectionId", item.connectionId)
                        put("caregiverId", item.caregiverId)
                        put("name", item.name)
                        put("email", item.email)
                    }
                )
            }
        }.toString()

    private fun readStoredList(key: String): List<StoredConnection> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.mapNotNull { element ->
                val obj = element.jsonObject
                val connectionId = obj["connectionId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val caregiverId = obj["caregiverId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                StoredConnection(
                    connectionId = connectionId,
                    caregiverId = caregiverId,
                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
            }
        }.getOrDefault(emptyList())
    }

    private data class LoadedSharingData(
        val connections: ConnectionLists,
        val patients: List<AccessiblePatient>,
        val acceptedIncoming: List<CaregiverConnection>,
        val acceptedOutgoing: List<CaregiverConnection>,
        val declined: List<CaregiverConnection>
    )

    private data class StoredConnection(
        val connectionId: String,
        val caregiverId: String,
        val name: String,
        val email: String
    )

    private companion object {
        const val POLL_INTERVAL_MS = 10_000L
        const val PREFIX_ACCEPTED_IN = "accepted_in"
        const val PREFIX_ACCEPTED_OUT = "accepted_out"
        const val PREFIX_DECLINED = "declined"
        val json = Json { ignoreUnknownKeys = true }
        val sessionAcceptedIds = mutableSetOf<String>()
    }
}
