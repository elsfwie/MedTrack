package com.example.medtrack.repository

import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

// Panggilan caregiver ke backend asli (login, register, pasien, kode klaim).
// Pola sama dengan PatientAuthApi: HttpURLConnection mentah, tanpa dependensi baru.
//
// offline: true kalau backend tidak bisa dihubungi -> layar menampilkan popup.
// useDummy: dipilih user lewat popup "Use Dummy"; seluruh sesi memakai data dummy.
// shortcut: token hanya di memori, hilang saat app dimatikan, dan useDummy tidak
// pernah direset ke false otomatis; upgrade: simpan token di SessionStore dan
// reset useDummy saat proses backend berikutnya berhasil.
object BackendApi {

    private const val BASE_URL = "http://10.0.2.2:8000"

    private val json = Json { ignoreUnknownKeys = true }

    val offline = MutableStateFlow(false)

    var useDummy: Boolean = false

    var token: String? = null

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

    // Buat pasien di backend, balikan id pasien versi backend.
    suspend fun createPatient(
        name: String,
        age: Int,
        emergencyContact: String?
    ): String = withContext(Dispatchers.IO) {
        val response = post(
            path = "/patients",
            body = buildJsonObject {
                put("name", name)
                put("age", age)
                emergencyContact?.let { put("emergency_contact", it) }
            },
            authorized = true,
            expectedStatus = 201
        ).jsonObject

        response["id"]!!.jsonPrimitive.content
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

    // Gagal jaringan -> IOException (pemanggil menandai offline).
    // Backend menolak -> IllegalArgumentException dengan detail dari backend.
    private fun request(
        method: String,
        path: String,
        body: String?,
        authorized: Boolean
    ): String {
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

        return text
    }

    private suspend fun post(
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

    private suspend fun get(path: String): kotlinx.serialization.json.JsonElement {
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
