package com.example.medtrack.repository

import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionLists
import com.example.medtrack.model.sharing.ConnectionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URLEncoder

// Sharing lewat backend asli. Data dummy hanya dipakai jika user memilih Use Dummy.
// Backend mati -> BackendApi.offline = true supaya layar menampilkan popup offline.
class BackendSharingRepository(
    private val fallback: FakeSharingRepository = FakeSharingRepository()
) : SharingRepository {

    private suspend fun <T> online(
        dummy: suspend () -> T,
        emptyOnMissingToken: (() -> T)? = null,
        call: suspend () -> T
    ): T {
        if (BackendApi.useDummy) {
            return dummy()
        }
        if (BackendApi.token.isNullOrBlank()) {
            return emptyOnMissingToken?.invoke()
                ?: throw IllegalStateException("Please log in as an online caregiver.")
        }
        return try {
            call().also { BackendApi.offline.value = false }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            android.util.Log.e("BackendSharing", "backend offline", exception)
            BackendApi.offline.value = true
            throw exception
        }
    }

    override suspend fun searchCaregivers(query: String): List<CaregiverSearchResult> =
        online(
            dummy = { fallback.searchCaregivers(query) },
            emptyOnMissingToken = { emptyList() }
        ) {
            parseCaregivers(BackendApi.get("/caregivers?q=" + URLEncoder.encode(query, "UTF-8")).jsonArray)
        }

    override suspend fun getConnections(): ConnectionLists =
        online(
            dummy = { fallback.getConnections() },
            emptyOnMissingToken = { ConnectionLists() }
        ) {
            parseConnections(BackendApi.get("/connections").jsonObject)
        }

    override suspend fun getAccessiblePatients(): List<AccessiblePatient> =
        online(
            dummy = { fallback.getAccessiblePatients() },
            emptyOnMissingToken = { emptyList() }
        ) {
            parsePatients(BackendApi.get("/patients").jsonArray)
        }

    override suspend fun sendConnectionRequest(caregiverId: String) {
        online(dummy = { fallback.sendConnectionRequest(caregiverId) }) {
            BackendApi.post(
                path = "/connections",
                body = buildJsonObject { put("caregiver_id", caregiverId) },
                authorized = true
            )
        }
    }

    override suspend fun acceptConnectionRequest(connectionId: String) {
        online(dummy = { fallback.acceptConnectionRequest(connectionId) }) {
            BackendApi.post(
                path = "/connections/$connectionId/accept",
                body = buildJsonObject { },
                authorized = true
            )
        }
    }

    override suspend fun declineConnectionRequest(connectionId: String) {
        online(dummy = { fallback.declineConnectionRequest(connectionId) }) {
            BackendApi.post(
                path = "/connections/$connectionId/decline",
                body = buildJsonObject { },
                authorized = true
            )
        }
    }

    override suspend fun disconnectConnection(connectionId: String) {
        online(dummy = { fallback.disconnectConnection(connectionId) }) {
            BackendApi.post(
                path = "/connections/$connectionId/disconnect",
                body = buildJsonObject { },
                authorized = true
            )
        }
    }

    override suspend fun sharePatient(patientId: String, caregiverId: String) {
        online(dummy = { fallback.sharePatient(patientId, caregiverId) }) {
            BackendApi.post(
                path = "/patients/$patientId/share",
                body = buildJsonObject { put("caregiver_id", caregiverId) },
                authorized = true
            )
        }
    }

    private fun parseCaregivers(items: kotlinx.serialization.json.JsonArray): List<CaregiverSearchResult> {
        return items.map { item ->
            val obj = item.jsonObject
            CaregiverSearchResult(
                id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                status = when (obj["status"]?.jsonPrimitive?.contentOrNull) {
                    "accepted" -> ConnectionStatus.CONNECTED
                    "sent" -> ConnectionStatus.REQUEST_SENT
                    "received" -> ConnectionStatus.REQUEST_RECEIVED
                    else -> ConnectionStatus.NONE
                }
            )
        }
    }

    private fun parseConnections(obj: kotlinx.serialization.json.JsonObject): ConnectionLists {
        fun list(key: String) = obj[key]?.jsonArray?.mapNotNull { item ->
            val entry = item.jsonObject
            val connectionId = entry["connection_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val caregiverId = entry["caregiver_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            CaregiverConnection(
                connectionId = connectionId,
                caregiverId = caregiverId,
                name = entry["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                email = entry["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                isIncoming = entry["is_incoming"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        } ?: emptyList()

        return ConnectionLists(
            received = list("received"),
            sent = list("sent"),
            connected = list("connected")
        )
    }

    private fun parsePatients(items: kotlinx.serialization.json.JsonArray): List<AccessiblePatient> {
        return items.mapNotNull { item ->
            val obj = item.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            AccessiblePatient(
                id = id,
                name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                age = obj["age"]?.jsonPrimitive?.intOrNull ?: 0,
                gender = obj["gender"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: "Not specified",
                emergencyContact = obj["emergency_contact"]?.jsonPrimitive?.contentOrNull,
                sharedBy = obj["shared_by"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
}
