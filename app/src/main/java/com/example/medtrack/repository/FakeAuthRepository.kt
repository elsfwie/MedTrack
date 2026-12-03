package com.example.medtrack.repository

import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.UserRole
import com.example.medtrack.validation.AuthValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

// Authentication demo lokal existing; bukan authentication server.
class FakeAuthRepository(
    private val sessionStore: SessionStore,
    private val applicationScope: CoroutineScope
) : AuthRepository {

    private data class DemoAccount(
        val user: AuthUser,
        val password: String
    )

    private val accounts = mutableMapOf(
        "caregiver@gmail.com" to DemoAccount(
            user = AuthUser(
                id = "demo_acc_caregiver",
                role = UserRole.CAREGIVER,
                email = "caregiver@gmail.com",
                name = "JohnDoe"
            ),
            password = "MedTrack123"
        )
    )

    private val _currentUser = MutableStateFlow<AuthUser?>(null)
    override val currentUser: StateFlow<AuthUser?> =
        _currentUser.asStateFlow()

    private val _sessionState =
        MutableStateFlow<AuthSession>(AuthSession.Checking)
    override val sessionState: StateFlow<AuthSession> =
        _sessionState.asStateFlow()

    private val _restoreError = MutableStateFlow<String?>(null)

    override val restoreError: StateFlow<String?> = _restoreError.asStateFlow()

    private var restoring = false

    init {
        restoreSession()
    }

    override fun restoreSession() {
        if (restoring || _sessionState.value != AuthSession.Checking) {
            return
        }

        restoring = true
        _restoreError.value = null

        applicationScope.launch {
            try {
                // Kembalikan juga token backend supaya panggilan sharing/pasien
                // tetap punya akses setelah app direstart.
                BackendApi.token = sessionStore.readToken()
                publish(sessionStore.read())
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _restoreError.value =
                    "Unable to restore session. Please try again."
            } finally {
                restoring = false
            }
        }
    }

    private fun normalizeEmail(email: String): String {
        return email.trim().lowercase(Locale.ROOT)
    }

    private fun publish(user: AuthUser?) {
        _currentUser.value = user
        _sessionState.value = if (user == null) {
            AuthSession.SignedOut
        } else {
            AuthSession.SignedIn(user)
        }
    }

    private suspend fun persistSignIn(
        user: AuthUser,
        afterSave: () -> Unit = {}
    ) {
        // Penyimpanan dan publikasi sesi diselesaikan sebagai satu operasi.
        // Pergantian navigation dapat membatalkan ViewModel pemanggil.
        withContext(NonCancellable) {
            sessionStore.save(user)
            sessionStore.saveToken(BackendApi.token)
            afterSave()
            publish(user)
        }
    }

    override suspend fun loginCaregiver(
        email: String,
        password: String
    ): Result<AuthUser> {
        // Backend dulu; kalau backend tidak jalan, popup offline muncul di layar
        // dan user bisa memakai data dummy lewat BackendApi.useDummy.
        if (!BackendApi.useDummy) {
            try {
                val backendUser = BackendApi.login(
                    email = normalizeEmail(email),
                    password = password
                )
                persistSignIn(backendUser)
                return Result.success(backendUser)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: java.io.IOException) {
                return Result.failure(exception)
            } catch (exception: IllegalArgumentException) {
                return Result.failure(exception)
            }
        }

        delay(1000)

        val account = accounts[normalizeEmail(email)]

        if (account == null || account.password != password) {
            return Result.failure(
                IllegalArgumentException("Incorrect email or password.")
            )
        }

        persistSignIn(account.user)
        return Result.success(account.user)
    }

    // login google, backend saja
    override suspend fun loginCaregiverGoogle(idToken: String): Result<AuthUser> =
        try {
            val backendUser = BackendApi.loginGoogle(idToken)
            persistSignIn(backendUser)
            Result.success(backendUser)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: java.io.IOException) {
            Result.failure(exception)
        } catch (exception: IllegalArgumentException) {
            Result.failure(exception)
        }

    override suspend fun registerCaregiver(
        name : String,
        email: String,
        password: String
    ): Result<AuthUser> {
        val emailError = AuthValidator.validateRegisterEmail(email)
        if (emailError != null) {
            return Result.failure(
                IllegalArgumentException(emailError)
            )
        }

        val normalizedEmail = normalizeEmail(email)

        // Sama seperti login: backend asli dulu, dummy hanya kalau backend mati.
        if (!BackendApi.useDummy) {
            try {
                val backendUser = BackendApi.register(
                    name = name.trim(),
                    email = normalizedEmail,
                    password = password
                )
                persistSignIn(backendUser)
                return Result.success(backendUser)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: java.io.IOException) {
                return Result.failure(exception)
            } catch (exception: IllegalArgumentException) {
                return Result.failure(exception)
            }
        }

        delay(1000)

        if (accounts.containsKey(normalizedEmail)) {
            return Result.failure(
                IllegalArgumentException("Email is already registered.")
            )
        }

        val user = AuthUser(
            id = UUID.randomUUID().toString(),
            role = UserRole.CAREGIVER,
            name= name.trim(),
            email = normalizedEmail
        )

        persistSignIn(user) {
            accounts[normalizedEmail] = DemoAccount(
                user = user,
                password = password
            )
        }

        return Result.success(user)
    }

    override suspend fun loginPatient(
        code: String,
        age: Int,
        deviceId: String
    ): Result<AuthUser> {
        // Patient login is real now: it claims the code on the backend and binds this device.
        val result = PatientAuthApi.claim(
            code = code,
            age = age,
            deviceId = deviceId
        )

        result.onSuccess { user ->
            persistSignIn(user)
        }

        return result
    }

    override suspend fun logout(): Result<Unit> {
        BackendApi.token = null
        withContext(NonCancellable) {
            sessionStore.clear()
            publish(null)
        }

        return Result.success(Unit)
    }
}