package com.example.medtrack.ui.screens.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.model.UserProfile
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.LocalDataRepository
import com.example.medtrack.validation.AuthValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CaregiverProfileUiState(
    val profile: UserProfile? = null,
    val isLoading: Boolean = true,
    val name: String = "",
    val email: String = "",
    val nameError: String? = null,
    val emailError: String? = null,
    val error: String? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CaregiverProfileViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val repository: LocalDataRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CaregiverProfileUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                authRepository.currentUser
                    .filterNotNull()
                    .flatMapLatest { user ->
                        repository.observeProfile(user)
                    }
                    .collect { profile ->
                        _uiState.update { current ->
                            if (profile == null) {
                                current.copy(
                                    profile = null,
                                    isLoading = false,
                                    error = "Profile was not found."
                                )
                            } else {
                                // draft ikut data terbaru kalau user belum mengetik
                                val initializeDraft = current.profile == null ||
                                        (current.name == current.profile.name &&
                                                current.email == current.profile.email)
                                current.copy(
                                    profile = profile,
                                    isLoading = false,
                                    name = if (initializeDraft) {
                                        profile.name
                                    } else {
                                        current.name
                                    },
                                    email = if (initializeDraft) {
                                        profile.email
                                    } else {
                                        current.email
                                    },
                                    error = null
                                )
                            }
                        }
                    }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Unable to load profile."
                    )
                }
            }
        }
    }

    init {
        // sinkron profil dari backend
        if (backendActive()) {
            viewModelScope.launch {
                combine(
                    authRepository.currentUser.filterNotNull(),
                    BackendApi.dataVersion
                ) { user, _ -> user }
                    .collectLatest { user ->
                        try {
                            repository.observeProfile(user).first() // pastikan baris ada
                            val (name, email) = BackendApi.getMyProfile()
                            repository.updateCaregiverProfile(user.id, name, email)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            // backend mati, pakai lokal
                        }
                    }
            }
        }
    }

    private fun backendActive() = !BackendApi.useDummy && BackendApi.token != null

    fun onNameChanged(name: String) {
        if (_uiState.value.isSaving || _uiState.value.isSaved) return

        _uiState.update {
            it.copy(name = name, nameError = null, error = null)
        }
    }

    fun onEmailChanged(email: String) {
        if (_uiState.value.isSaving || _uiState.value.isSaved) return

        _uiState.update {
            it.copy(email = email, emailError = null, error = null)
        }
    }

    fun save() {
        val current = _uiState.value

        if (
            current.isLoading ||
            current.isSaving ||
            current.isSaved ||
            current.profile == null
        ) {
            return
        }

        val name = current.name.trim()
        val email = current.email.trim()
        val nameError = if (name.isBlank()) "Name is required." else null
        val emailError = AuthValidator.validateEmail(email)

        _uiState.update {
            it.copy(
                name = name,
                email = email,
                nameError = nameError,
                emailError = emailError,
                error = null
            )
        }

        if (nameError != null || emailError != null) return

        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            try {
                val activeUser = authRepository.currentUser.first()
                if (activeUser == null) {
                    _uiState.update {
                        it.copy(error = "Session expired. Please sign in again.")
                    }
                    return@launch
                }

                if (backendActive()) {
                    // simpan ke backend dulu, Room cuma salin balasannya
                    val (savedName, savedEmail) = BackendApi.updateMyName(name)
                    repository.updateCaregiverProfile(
                        userId = activeUser.id,
                        name = savedName,
                        email = savedEmail
                    )
                } else {
                    repository.updateCaregiverProfile(
                        userId = activeUser.id,
                        name = name,
                        email = email
                    )
                }
                _uiState.update { it.copy(isSaved = true) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(error = "Unable to save profile. Please try again.")
                }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}