package com.example.medtrack.repository

import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// Panggilan caregiver ke backend asli (login, register, pasien, kode klaim).
// Pola sama dengan PatientAuthApi: HttpURLConnection mentah, tanpa dependensi baru.
//
// offline: true kalau backend tidak bisa dihubungi -> layar menampilkan popup.
// useDummy: dipilih user lewat popup "Use Dummy"; seluruh sesi memakai data dummy.
// shortcut: token hanya di memori, hilang saat app dimatikan, dan useDummy tidak
// pernah direset ke false otomatis; upgrade: simpan token di SessionStore dan
// reset useDummy saat proses backend berikutnya berhasil.
object BackendApi {

    private val BASE_URL = com.example.medtrack.BuildConfig.BACKEND_BASE_URL

    private val json = Json { ignoreUnknownKeys = true }
    private val medicationLogTimeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

    val offline = MutableStateFlow(false)

    var useDummy: Boolean = false

    var token: String? = null

    // Status koneksi backend untuk indikator di header. Di-update heartbeat tiap 5 detik.
    val online = MutableStateFlow(false)

    // Naik setiap kali data pasien berubah di backend (create/delete),
    // dipakai layar daftar pasien untuk auto-refresh.
    val dataVersion = MutableStateFlow(0)

    // Ping /health secara berkala supaya indikator online/offline akurat.
    fun startHeartbeat(scope: kotlinx.coroutines.CoroutineScope) {
        scope.launch {
            while (true) {
                val wasOnline = online.value
                online.value = ping()
                // online lagi, muat ulang
                if (!wasOnline && online.value) dataVersion.value += 1
                delay(5_000)
            }
        }
    }

    private suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        try {
            val connection = URL("$BASE_URL/health").openConnection() as HttpURLConnection
            connection.connectTimeout = 2_000
            connection.readTimeout = 2_000
            val status = connection.responseCode
            connection.disconnect()
            status in 200..299
        } catch (exception: Exception) {
            false
        }
    }

    // Register caregiver ke backend, lalu langsung login supaya dapat token.
    suspend fun register(
        name: String,
        email: String,
        password: String
    ): AuthUser = withContext(Dispatchers.IO) {
        post(
            path = "/register",
            body = buildJsonObject {
                put("name", name)
                put("email", email)
                put("password", password)
            },
            expectedStatus = 201
        )
        login(email = email, password = password)
    }

    // Login caregiver ke backend. Simpan access_token untuk panggilan berikutnya.
    suspend fun login(
        email: String,
        password: String
    ): AuthUser = withContext(Dispatchers.IO) {
        val loginResponse = post(
            path = "/login",
            body = buildJsonObject {
                put("email", email)
                put("password", password)
            }
        ).jsonObject

        token = loginResponse["access_token"]?.jsonPrimitive?.content

        // /login hanya mengembalikan token; identitas user diambil dari /me.
        val me = get(path = "/me").jsonObject

        AuthUser(
            id = me["id"]!!.jsonPrimitive.content,
            role = UserRole.CAREGIVER,
            email = me["email"]?.jsonPrimitive?.content ?: email,
            name = me["name"]?.jsonPrimitive?.content ?: ""
        )
    }

    // login lewat google
    suspend fun loginGoogle(idToken: String): AuthUser = withContext(Dispatchers.IO) {
        val loginResponse = post(
            path = "/login/google",
            body = buildJsonObject { put("id_token", idToken) }
        ).jsonObject

        token = loginResponse["access_token"]?.jsonPrimitive?.content

        val me = get(path = "/me").jsonObject

        AuthUser(
            id = me["id"]!!.jsonPrimitive.content,
            role = UserRole.CAREGIVER,
            email = me["email"]?.jsonPrimitive?.content.orEmpty(),
            name = me["name"]?.jsonPrimitive?.content.orEmpty()
        )
    }

    // Profil caregiver dari backend: Pair(name, email).
    suspend fun getMyProfile(): Pair<String, String> = withContext(Dispatchers.IO) {
        val me = get(path = "/me").jsonObject
        Pair(
            me["name"]?.jsonPrimitive?.content.orEmpty(),
            me["email"]?.jsonPrimitive?.content.orEmpty()
        )
    }

    // Simpan nama ke backend. Email tidak bisa diubah, phone dikirim ulang biar tidak hilang.
    suspend fun updateMyName(name: String): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val current = get(path = "/me").jsonObject
            val phone = current["phone"]?.jsonPrimitive?.contentOrNull
            val updated = json.parseToJsonElement(
                request(
                    method = "PUT",
                    path = "/me",
                    body = buildJsonObject {
                        put("name", name)
                        put("phone", phone)
                    }.toString(),
                    authorized = true
                )
            ).jsonObject
            Pair(
                updated["name"]?.jsonPrimitive?.content.orEmpty(),
                updated["email"]?.jsonPrimitive?.content.orEmpty()
            )
        }

    // Buat pasien di backend, balikan id pasien versi backend.
    suspend fun createPatient(
        name: String,
        age: Int,
        emergencyContact: String?,
        gender: String,
        medicalNotes: String,
        emergencyContactName: String?
    ): String = withContext(Dispatchers.IO) {
        val response = post(
            path = "/patients",
            body = buildJsonObject {
                put("name", name)
                put("age", age)
                emergencyContact?.let { put("emergency_contact", it) }
                put("gender", gender)
                put("medical_notes", medicalNotes)
                emergencyContactName?.let { put("emergency_contact_name", it) }
            },
            authorized = true,
            expectedStatus = 201
        ).jsonObject

        dataVersion.value += 1
        response["id"]!!.jsonPrimitive.content
    }

    // Satu pasien dari backend (untuk layar detail).
    suspend fun getPatient(patientId: String): kotlinx.serialization.json.JsonElement? =
        withContext(Dispatchers.IO) {
            try {
                get(path = "/patients/$patientId")
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: IOException) {
                throw exception
            } catch (exception: IllegalArgumentException) {
                null // 404: pasien tidak ada di backend
            }
        }

    // Hapus pasien di backend (hanya pembuatnya yang boleh).
    suspend fun deletePatient(patientId: String) = withContext(Dispatchers.IO) {
        request(
            method = "DELETE",
            path = "/patients/$patientId",
            body = null,
            authorized = true
        )
        dataVersion.value += 1
    }

    // Jadwal obat pasien (caregiver): tambah.
    // times: satu baris backend per jam minum agar tiap dosis punya status sendiri.
    suspend fun createMedication(
        patientId: String,
        name: String,
        dosage: String?,
        times: List<String>
    ) = withContext(Dispatchers.IO) {
        request(
            method = "POST",
            path = "/patients/$patientId/medications",
            body = buildJsonObject {
                put("name", name)
                dosage?.let { put("dosage", it) }
                put(
                    "times",
                    kotlinx.serialization.json.JsonArray(
                        times.map { kotlinx.serialization.json.JsonPrimitive(it) }
                    )
                )
            }.toString(),
            authorized = true
        )
        dataVersion.value += 1
    }

    // Jadwal obat: ubah. Semua jam minum dikirim sekaligus.
    suspend fun updateMedication(
        medicationId: String,
        name: String,
        dosage: String?,
        times: List<String>
    ) = withContext(Dispatchers.IO) {
        request(
            method = "PUT",
            path = "/medications/$medicationId",
            body = buildJsonObject {
                put("name", name)
                dosage?.let { put("dosage", it) }
                put(
                    "times",
                    kotlinx.serialization.json.JsonArray(
                        times.map { kotlinx.serialization.json.JsonPrimitive(it) }
                    )
                )
            }.toString(),
            authorized = true
        )
        dataVersion.value += 1
    }

    // Jadwal obat: hapus.
    suspend fun deleteMedication(medicationId: String) = withContext(Dispatchers.IO) {
        request(
            method = "DELETE",
            path = "/medications/$medicationId",
            body = null,
            authorized = true
        )
        dataVersion.value += 1
    }

    // Jadwal obat pasien (caregiver): daftar.
    suspend fun getMedications(
        patientId: String,
        logDate: LocalDate = LocalDate.now()
    ): kotlinx.serialization.json.JsonArray =
        withContext(Dispatchers.IO) {
            get(path = "/patients/$patientId/medications?log_date=$logDate").jsonArray
        }

    suspend fun logMedicationStatus(
        patientId: String,
        medicationId: String,
        status: String,
        logDate: LocalDate = LocalDate.now()
    ) = withContext(Dispatchers.IO) {
        require(status == "taken" || status == "skipped") {
            "Medication status must be taken or skipped."
        }
        request(
            method = "POST",
            path = "/patients/$patientId/medications/$medicationId/log",
            body = buildJsonObject {
                put("status", status)
                put("date", logDate.toString())
                put("current_time", LocalTime.now().format(medicationLogTimeFormat))
            }.toString(),
            authorized = true
        )
        offline.value = false
        dataVersion.value += 1
    }

    // Ubah pasien di backend (hanya pembuatnya yang boleh).
    suspend fun updatePatient(
        patientId: String,
        name: String,
        age: Int,
        emergencyContact: String?,
        gender: String,
        medicalNotes: String,
        emergencyContactName: String?
    ) = withContext(Dispatchers.IO) {
        request(
            method = "PUT",
            path = "/patients/$patientId",
            body = buildJsonObject {
                put("name", name)
                put("age", age)
                emergencyContact?.let { put("emergency_contact", it) }
                put("gender", gender)
                put("medical_notes", medicalNotes)
                emergencyContactName?.let { put("emergency_contact_name", it) }
            }.toString(),
            authorized = true
        )
        dataVersion.value += 1
    }

    // Buat kode klaim 6 karakter untuk pasien. Kode mentah hanya muncul sekali.
    suspend fun makeCode(patientId: String): String = withContext(Dispatchers.IO) {
        val response = post(
            path = "/patients/$patientId/code",
            body = buildJsonObject { },
            authorized = true
        ).jsonObject

        response["code"]!!.jsonPrimitive.content
    }

    // Ambil kode klaim yang tersimpan di backend (untuk tampil ulang di detail pasien).
    suspend fun getCode(patientId: String): String = withContext(Dispatchers.IO) {
        val response = get(path = "/patients/$patientId/code").jsonObject

        response["code"]!!.jsonPrimitive.content
    }

    // kode + status hp terikat
    suspend fun getCodeWithBinding(patientId: String): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val response = get(path = "/patients/$patientId/code").jsonObject
            val code = response["code"]!!.jsonPrimitive.content
            val bound = response["bound"]?.jsonPrimitive?.booleanOrNull == true
            val device = response["device_name"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: "a phone"
            val since = response["bound_at"]?.jsonPrimitive?.contentOrNull?.let {
                runCatching {
                    java.time.OffsetDateTime.parse(it)
                        .atZoneSameInstant(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))
                }.getOrNull()
            }
            val label = if (bound) {
                "Already used on $device" + (since?.let { " since $it" } ?: "") +
                    ".\nA new phone using this code will take over."
            } else {
                "Not used on any phone yet."
            }
            code to label
        }

    // Gagal jaringan -> IOException (pemanggil menandai offline).
    // Backend menolak -> IllegalArgumentException dengan detail dari backend.
    // Selalu di Dispatchers.IO: Android melarang network di main thread.
    internal suspend fun request(
        method: String,
        path: String,
        body: String?,
        authorized: Boolean
    ): String = withContext(Dispatchers.IO) {
        val connection = URL("$BASE_URL$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.setRequestProperty("Content-Type", "application/json")
        if (authorized) {
            connection.setRequestProperty("Authorization", "Bearer $token")
        }
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { stream ->
                stream.write(body.toByteArray())
            }
        }

        val status = connection.responseCode
        val text = (
                if (status in 200..299) connection.inputStream
                else connection.errorStream
                )?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()

        if (status !in 200..299) {
            val detail = runCatching {
                json.parseToJsonElement(text).jsonObject["detail"]?.jsonPrimitive?.content
            }.getOrNull() ?: "Request gagal."
            throw IllegalArgumentException(detail)
        }

        text
    }

    internal suspend fun post(
        path: String,
        body: kotlinx.serialization.json.JsonObject,
        authorized: Boolean = false,
        expectedStatus: Int = 200
    ): kotlinx.serialization.json.JsonElement {
        val text = try {
            request(method = "POST", path = path, body = body.toString(), authorized = authorized)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IllegalArgumentException) {
            throw exception
        } catch (exception: Exception) {
            throw IOException("Backend tidak bisa dihubungi.", exception)
        }

        offline.value = false
        return if (text.isBlank()) json.parseToJsonElement("{}") else json.parseToJsonElement(text)
    }

    internal suspend fun get(path: String): kotlinx.serialization.json.JsonElement {
        val text = try {
            request(method = "GET", path = path, body = null, authorized = true)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IllegalArgumentException) {
            throw exception
        } catch (exception: Exception) {
            throw IOException("Backend tidak bisa dihubungi.", exception)
        }

        offline.value = false
        return json.parseToJsonElement(text)
    }
}