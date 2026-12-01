package com.example.medtrack.repository

import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.MedicationSchedule
import com.example.medtrack.model.UserRole
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

// Patient claim call to the real backend POST /claim.
// Host comes from BuildConfig.BACKEND_BASE_URL (set per machine via local.properties).
object PatientAuthApi {

    private val BASE_URL = com.example.medtrack.BuildConfig.BACKEND_BASE_URL

    private val json = Json { ignoreUnknownKeys = true }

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
            }.toString()

            val connection = URL("$BASE_URL/claim").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.outputStream.use { stream ->
                stream.write(body.toByteArray())
            }

            val status = connection.responseCode
            val text = (
                if (status in 200..299) connection.inputStream
                else connection.errorStream
                )?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()

            if (status !in 200..299) {
                val message = runCatching {
                    json.parseToJsonElement(text)
                        .jsonObject["detail"]?.jsonPrimitive?.content
                }.getOrNull() ?: "Code or age is wrong."
                android.util.Log.e("PatientClaim", "claim http $status: $message")
                return@withContext Result.failure(
                    IllegalArgumentException(message)
                )
            }

            val patient = json.parseToJsonElement(text).jsonObject
            android.util.Log.e("PatientClaim", "claim ok: $text")
            Result.success(
                AuthUser(
                    id = patient["patient_id"]!!.jsonPrimitive.content,
                    role = UserRole.PATIENT,
                    name = patient["name"]?.let { it.jsonPrimitive.content }
                )
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
    }

    // Profil pasien dari backend. Autentikasi pasien pakai device binding
    // (header X-Patient-Id + X-Device-Id), bukan token.
    suspend fun getMe(
        patientId: String,
        deviceId: String
    ): PatientProfileData? = withContext(Dispatchers.IO) {
        try {
            val connection = URL("$BASE_URL/patient/me").openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("X-Patient-Id", patientId)
            connection.setRequestProperty("X-Device-Id", deviceId)
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000

            val status = connection.responseCode
            val text = (
                if (status in 200..299) connection.inputStream
                else connection.errorStream
                )?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()

            if (status !in 200..299) {
                return@withContext null
            }

            val me = json.parseToJsonElement(text).jsonObject
            PatientProfileData(
                name = me["name"]?.jsonPrimitive?.content ?: "",
                age = me["age"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                emergencyContact = me["emergency_contact"]?.jsonPrimitive?.content ?: "",
                medicalNotes = me["medical_notes"]?.jsonPrimitive?.content ?: ""
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            null // backend mati -> layar tetap tampil dengan data kosong
        }
    }
    suspend fun getMyMedications(
        patientId: String,
        deviceId: String
    ): List<MedicationSchedule> =
        withContext(Dispatchers.IO) {
            try {
                val connection = URL("$BASE_URL/patient/medications").openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("X-Patient-Id", patientId)
                connection.setRequestProperty("X-Device-Id", deviceId)
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000

                val status = connection.responseCode
                val text = (
                    if (status in 200..299) connection.inputStream
                    else connection.errorStream
                    )?.bufferedReader()?.use { it.readText() } ?: ""
                connection.disconnect()

                if (status !in 200..299) {
                    android.util.Log.e("PatientMeds", "status $status: $text")
                    return@withContext emptyList()
                }

                json.parseToJsonElement(text).jsonArray.map { item ->
                    val obj = item.jsonObject
                    // backend balikin time HH:MM:SS dan status_today bisa null
                    val rawTime = obj["time"]?.jsonPrimitive?.content ?: ""
                    val status = obj["status_today"]
                    MedicationSchedule(
                        ownerId = patientId,
                        id = obj["id"]!!.jsonPrimitive.content,
                        date = LocalDate.now().toString(),
                        medicineName = obj["name"]?.jsonPrimitive?.content ?: "",
                        dose = obj["dosage"]?.jsonPrimitive?.content ?: "",
                        time = rawTime.split(":").take(2).joinToString(":"),
                        status = if (status == null || status is kotlinx.serialization.json.JsonNull) {
                            "Pending"
                        } else {
                            status.jsonPrimitive.content
                        }
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                android.util.Log.e("PatientMeds", "fetch failed", exception)
                emptyList()
            }
        }
    // Daftar caregiver yang mengelola pasien ini (device binding).
    suspend fun getMyCaregivers(
        patientId: String,
        deviceId: String
    ): List<CaregiverSearchResult> = withContext(Dispatchers.IO) {
        try {
            val connection = URL("$BASE_URL/patient/caregivers").openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("X-Patient-Id", patientId)
            connection.setRequestProperty("X-Device-Id", deviceId)
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000

            val status = connection.responseCode
            val text = (
                if (status in 200..299) connection.inputStream
                else connection.errorStream
                )?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()

            if (status !in 200..299) {
                return@withContext emptyList()
            }

            json.parseToJsonElement(text).jsonArray.map { item ->
                val obj = item.jsonObject
                CaregiverSearchResult(
                    id = obj["id"]!!.jsonPrimitive.content,
                    name = obj["name"]?.jsonPrimitive?.content ?: "",
                    email = obj["email"]?.jsonPrimitive?.content ?: "",
                    status = ConnectionStatus.CONNECTED
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            emptyList()
        }
    }
}
data class PatientProfileData(
    val name: String,
    val age: Int,
    val emergencyContact: String,
    val medicalNotes: String
)
