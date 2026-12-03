package com.example.medtrack.repository

import com.example.medtrack.BuildConfig
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserRole
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionStatus
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class PatientMedicationAccessDenied :
    IOException("Akses perangkat pasien ditolak.")

object PatientAuthApi {

    private val baseUrl = BuildConfig.BACKEND_BASE_URL
    private val json = Json { ignoreUnknownKeys = true }
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    suspend fun claim(
        code: String,
        age: Int,
        deviceId: String
    ): Result<AuthUser> = withContext(Dispatchers.IO) {
        try {
            val body = buildJsonObject {
                put("code", code)
                put("age", age)
                put("device_id", deviceId)
                // nama hp untuk caregiver
                put("device_name", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            }.toString()

            val connection = openConnection("/claim", "POST")

            try {
                connection.setRequestProperty("Content-Type", "application/json")
                connection.doOutput = true

                connection.outputStream.use { stream ->
                    stream.write(body.toByteArray(Charsets.UTF_8))
                }

                val status = connection.responseCode
                if (status !in 200..299) {
                    val errorBody = connection.errorStream
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()

                    val message = runCatching {
                        json.parseToJsonElement(errorBody)
                            .jsonObject["detail"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull() ?: "Code or age is wrong."

                    return@withContext Result.failure(
                        IllegalArgumentException(message)
                    )
                }

                val patient = json.parseToJsonElement(
                    readResponse(connection)
                ).jsonObject

                Result.success(
                    AuthUser(
                        id = requireNotNull(
                            patient["patient_id"]?.jsonPrimitive?.contentOrNull
                        ),
                        role = UserRole.PATIENT,
                        name = patient["name"]?.jsonPrimitive?.contentOrNull
                    )
                )
            } finally {
                connection.disconnect()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
    }

    suspend fun getMe(
        patientId: String,
        deviceId: String
    ): PatientProfileData? = withContext(Dispatchers.IO) {
        try {
            val me = json.parseToJsonElement(
                readPatientResource("/patient/me", patientId, deviceId)
            ).jsonObject

            PatientProfileData(
                name = me["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                age = me["age"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                emergencyContact = me["emergency_contact"]
                    ?.jsonPrimitive?.contentOrNull.orEmpty(),
                medicalNotes = me["medical_notes"]
                    ?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: PatientMedicationAccessDenied) {
            // 401: device tidak terikat, biar pemanggil logout
            throw exception
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getMyMedications(
        patientId: String,
        deviceId: String,
        // tanggal riwayat status
        date: LocalDate = LocalDate.now()
    ): List<MedicationSchedule> = withContext(Dispatchers.IO) {
        val today = date.toString()
        val body = readPatientResource(
            "/patient/medications?log_date=$today",
            patientId,
            deviceId
        )

        json.parseToJsonElement(body).jsonArray.map { item ->
            val medication = item.jsonObject
            val rawTime = medication["time"]?.jsonPrimitive?.contentOrNull

            MedicationSchedule(
                ownerId = patientId,
                id = requireNotNull(medication["id"]?.jsonPrimitive?.contentOrNull),
                date = today,
                medicineName = requireNotNull(
                    medication["name"]?.jsonPrimitive?.contentOrNull
                ),
                dose = medication["dosage"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                time = rawTime
                    ?.takeIf { it.isNotBlank() }
                    ?.let { LocalTime.parse(it).format(timeFormat) }
                    .orEmpty(),
                status = medication["status_today"]
                    ?.jsonPrimitive?.contentOrNull ?: "Pending"
            )
        }
    }

    suspend fun logMedicationStatus(
        patientId: String,
        deviceId: String,
        medicationId: String,
        status: String
    ): Unit = withContext(Dispatchers.IO) {
        require(status == "taken" || status == "skipped") {
            "Status obat tidak valid."
        }

        val connection = openConnection("/medications/$medicationId/log", "POST")
        try {
            connection.setRequestProperty("X-Patient-Id", patientId)
            connection.setRequestProperty("X-Device-Id", deviceId)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true

            val body = buildJsonObject {
                put("status", status)
                put("date", LocalDate.now().toString())
            }.toString()
            connection.outputStream.use { stream ->
                stream.write(body.toByteArray(Charsets.UTF_8))
            }

            val responseStatus = connection.responseCode
            if (responseStatus == 401 || responseStatus == 403) {
                throw PatientMedicationAccessDenied()
            }
            if (responseStatus !in 200..299) {
                val errorBody = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val message = runCatching {
                    json.parseToJsonElement(errorBody)
                        .jsonObject["detail"]?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: "Gagal memperbarui status obat."
                throw IOException(message)
            }

            readResponse(connection)
            Unit
        } finally {
            connection.disconnect()
        }
    }

    suspend fun getMyCaregivers(
        patientId: String,
        deviceId: String
    ): List<CaregiverSearchResult> = withContext(Dispatchers.IO) {
        try {
            val body = readPatientResource("/patient/caregivers", patientId, deviceId)

            json.parseToJsonElement(body).jsonArray.map { item ->
                val caregiver = item.jsonObject

                CaregiverSearchResult(
                    id = requireNotNull(caregiver["id"]?.jsonPrimitive?.contentOrNull),
                    name = caregiver["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    email = caregiver["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    status = ConnectionStatus.CONNECTED
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readPatientResource(
        path: String,
        patientId: String,
        deviceId: String
    ): String {
        val connection = openConnection(path, "GET")

        try {
            connection.setRequestProperty("X-Patient-Id", patientId)
            connection.setRequestProperty("X-Device-Id", deviceId)

            val status = connection.responseCode
            if (status == 401 || status == 403) {
                throw PatientMedicationAccessDenied()
            }
            if (status !in 200..299) {
                throw IOException("Permintaan data pasien gagal (HTTP $status).")
            }

            return readResponse(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(path: String, method: String): HttpURLConnection =
        (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 10_000
        }

    private fun readResponse(connection: HttpURLConnection): String =
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
}

data class PatientProfileData(
    val name: String,
    val age: Int,
    val emergencyContact: String,
    val medicalNotes: String
)