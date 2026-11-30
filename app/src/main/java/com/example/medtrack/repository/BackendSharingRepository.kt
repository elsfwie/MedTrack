package com.example.medtrack.repository

import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionLists
import com.example.medtrack.model.sharing.ConnectionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URLEncoder

// Sharing lewat backend asli. Backend mati -> fallback ke data dummy
// dan BackendApi.offline = true supaya layar menampilkan popup offline.
class BackendSharingRepository(
    private val fallback: FakeSharingRepository = FakeSharingRepository()
) : SharingRepository {

    // Backend dulu; kalau mati (atau user pilih Use Dummy) -> data dummy.
    private suspend fun <T> online(dummy: suspend () -> T, call: suspend () -> T): T {
        if (BackendApi.useDummy || BackendApi.token == null) {
            return dummy()
        }
        return try {
            call().also { BackendApi.offline.value = false }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            android.util.Log.e("BackendSharing", "backend offline", exception)
            BackendApi.offline.value = true
            dummy()
        }
    }

    override suspend fun searchCaregivers(query: String): List<CaregiverSearchResult> =
        online(dummy = { fallback.searchCaregivers(query) }) {
            parseCaregivers(BackendApi.get("/caregivers?q=" + URLEncoder.encode(query, "UTF-8")).jsonArray)
        }

    override suspend fun getConnections(): ConnectionLists =
        online(dummy = { fallback.getConnections() }) {
            parseConnections(BackendApi.get("/connections").jsonObject)
        }

    override suspend fun getAccessiblePatients(): List<AccessiblePatient> =
        online(dummy = { fallback.getAccessiblePatients() }) {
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
                id = obj["id"]!!.jsonPrimitive.content,
                name = obj["name"]!!.jsonPrimitive.content,
                email = obj["email"]!!.jsonPrimitive.content,
                status = when (obj["status"]?.jsonPrimitive?.content) {
                    "accepted" -> ConnectionStatus.CONNECTED
                    "sent" -> ConnectionStatus.REQUEST_SENT
                    "received" -> ConnectionStatus.REQUEST_RECEIVED
                    else -> ConnectionStatus.NONE
                }
            )
        }
    }

    private fun parseConnections(obj: kotlinx.serialization.json.JsonObject): ConnectionLists {
        fun list(key: String) = obj[key]?.jsonArray?.map { item ->
            val entry = item.jsonObject
            CaregiverConnection(
                connectionId = entry["connection_id"]!!.jsonPrimitive.content,
                caregiverId = entry["caregiver_id"]!!.jsonPrimitive.content,
                name = entry["name"]!!.jsonPrimitive.content,
                email = entry["email"]!!.jsonPrimitive.content
            )
        } ?: emptyList()

        return ConnectionLists(
            received = list("received"),
            sent = list("sent"),
            connected = list("connected")
        )
    }

    private fun parsePatients(items: kotlinx.serialization.json.JsonArray): List<AccessiblePatient> {
        return items.map { item ->
            val obj = item.jsonObject
            AccessiblePatient(
                id = obj["id"]!!.jsonPrimitive.content,
                name = obj["name"]!!.jsonPrimitive.content,
                age = obj["age"]!!.jsonPrimitive.content.toInt(),
                emergencyContact = obj["emergency_contact"]?.jsonPrimitive?.content,
                sharedBy = obj["shared_by"]?.jsonPrimitive?.content
            )
        }
    }
}
