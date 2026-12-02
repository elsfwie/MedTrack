package com.example.medtrack.repository

import com.example.medtrack.model.Patient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

// Pasien caregiver lewat backend asli. Daftar dibaca dari Supabase,
// bukan lagi dari database lokal. Backend mati -> fallback ke data lokal
// (dummy) dan popup offline lewat BackendApi.offline.
class BackendPatientRepository(
    private val fallback: PatientRepository
) : PatientRepository {

    private val cache = MutableStateFlow<List<Patient>>(emptyList())

    private companion object {
        const val POLL_INTERVAL_MS = 10_000L
    }

    override fun observePatients(): Flow<List<Patient>> = flow {
        if (BackendApi.useDummy || BackendApi.token == null) {
            emitAll(fallback.observePatients())
            return@flow
        }

        silentRefresh()

        // refresh tiap ada perubahan lokal + polling 10 dtk (perubahan dari HP lain)
        coroutineScope {
            launch {
                BackendApi.dataVersion.drop(1).collect { silentRefresh() }
            }
            launch {
                while (true) {
                    delay(POLL_INTERVAL_MS)
                    silentRefresh()
                }
            }
            emitAll(cache)
        }
    }

    private suspend fun silentRefresh() {
        try {
            refresh()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            // gagal sementara, pakai data terakhir
        }
    }

    override suspend fun getPatient(patientId: String): Patient? {
        if (BackendApi.useDummy || BackendApi.token == null) {
            return fallback.getPatient(patientId)
        }
        return try {
            val obj = BackendApi.get("/patients/$patientId").jsonObject
            parsePatient(obj)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IllegalArgumentException) {
            null // 404 dari backend
        } catch (exception: IOException) {
            BackendApi.offline.value = true
            throw exception
        }
    }

    override suspend fun addPatient(
        name: String,
        emergencyContactName: String?,
        age: Int,
        emergencyContact: String?,
        gender: String,
        medicalNotes: String
    ): Patient {
        if (BackendApi.useDummy || BackendApi.token == null) {
            return fallback.addPatient(
                name = name,
                emergencyContactName = emergencyContactName,
                age = age,
                emergencyContact = emergencyContact,
                gender = gender,
                medicalNotes = medicalNotes
            )
        }
        return try {
            val backendId = BackendApi.createPatient(
                name = name,
                age = age,
                emergencyContact = emergencyContact,
                gender = gender,
                medicalNotes = medicalNotes,
                emergencyContactName = emergencyContactName
            )
            refresh()
            Patient(
                id = backendId,
                createdBy = "",
                name = name.trim(),
                age = age,
                emergencyContact = emergencyContact?.trim()?.takeIf { it.isNotEmpty() },
                gender = gender,
                medicalNotes = medicalNotes.trim(),
                emergencyContactName = emergencyContactName?.trim()?.takeIf { it.isNotEmpty() },
                backendId = backendId
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            // Jangan fallback diam-diam: popup "Backend is not Online" di layar
            // tambah pasien harus muncul, pasien BELUM tersimpan di mana pun.
            BackendApi.offline.value = true
            throw exception
        }
    }

    override suspend fun updatePatient(
        patientId: String,
        emergencyContactName: String?,
        name: String,
        age: Int,
        emergencyContact: String?,
        gender: String,
        medicalNotes: String
    ) {
        if (BackendApi.useDummy || BackendApi.token == null) {
            return fallback.updatePatient(
                patientId = patientId,
                emergencyContactName = emergencyContactName,
                name = name,
                age = age,
                emergencyContact = emergencyContact,
                gender = gender,
                medicalNotes = medicalNotes
            )
        }
        try {
            BackendApi.updatePatient(
                patientId = patientId,
                name = name,
                age = age,
                emergencyContact = emergencyContact,
                gender = gender,
                medicalNotes = medicalNotes,
                emergencyContactName = emergencyContactName
            )
            refresh()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            BackendApi.offline.value = true
            fallback.updatePatient(
                patientId = patientId,
                emergencyContactName = emergencyContactName,
                name = name,
                age = age,
                emergencyContact = emergencyContact,
                gender = gender,
                medicalNotes = medicalNotes
            )
        }
    }

    override suspend fun deletePatient(patientId: String) {
        if (BackendApi.useDummy || BackendApi.token == null) {
            return fallback.deletePatient(patientId)
        }
        try {
            BackendApi.deletePatient(patientId)
            refresh()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            BackendApi.offline.value = true
            fallback.deletePatient(patientId)
        }
    }

    // Id backend sudah menjadi id utama, tidak perlu disimpan ulang.
    override suspend fun attachBackendId(patientId: String, backendId: String) {
        // no-op
    }

    private suspend fun refresh() = withContext(Dispatchers.IO) {
        // shared_by terisi hanya untuk pasien milik caregiver lain (shared to me);
        // daftar pasien sendiri dibaca SharingRepository lewat jalur yang sama.
        cache.value = BackendApi.get("/patients").jsonArray
            .map { item -> item.jsonObject }
            .filter { it["shared_by"]?.jsonPrimitive?.contentOrNull == null }
            .map { parsePatient(it) }
    }

    private fun parsePatient(obj: kotlinx.serialization.json.JsonObject): Patient {
        val id = obj["id"]!!.jsonPrimitive.content
        return Patient(
            id = id,
            createdBy = "",
            name = obj["name"]!!.jsonPrimitive.content,
            age = obj["age"]!!.jsonPrimitive.content.toInt(),
            emergencyContact = obj["emergency_contact"]?.jsonPrimitive?.content,
            gender = obj["gender"]?.jsonPrimitive?.content ?: "Not specified",
            medicalNotes = obj["medical_notes"]?.jsonPrimitive?.content ?: "",
            emergencyContactName = obj["emergency_contact_name"]?.jsonPrimitive?.content,
            backendId = id
        )
    }
}
