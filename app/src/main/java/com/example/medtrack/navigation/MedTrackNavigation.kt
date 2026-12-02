package com.example.medtrack.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.flow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.LastVisitedPage
import com.example.medtrack.model.UserRole
import com.example.medtrack.reminder.platform.NotificationPermissionModal
import com.example.medtrack.reminder.platform.areNotificationsEnabled
import com.example.medtrack.reminder.platform.openAppNotificationSettings
import com.example.medtrack.repository.AuthRepository
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.repository.PatientAuthApi
import com.example.medtrack.repository.PatientMedicationAccessDenied
import com.example.medtrack.repository.PatientProfileData
import com.example.medtrack.ui.app.AppUiState
import com.example.medtrack.ui.app.AppViewModel
import com.example.medtrack.ui.app.AppViewModelFactory
import com.example.medtrack.ui.components.DashboardLeaveHandler
import com.example.medtrack.ui.components.LogoutConfirmDialog
import com.example.medtrack.ui.components.OfflinePopup
import com.example.medtrack.ui.components.SharePatientModal
import com.example.medtrack.ui.screens.auth.CaregiverLoginScreen
import com.example.medtrack.ui.screens.auth.CaregiverRegisterScreen
import com.example.medtrack.ui.screens.auth.LoginViewModel
import com.example.medtrack.ui.screens.auth.LoginViewModelFactory
import com.example.medtrack.ui.screens.auth.PatientLoginScreen
import com.example.medtrack.ui.screens.auth.PatientLoginViewModel
import com.example.medtrack.ui.screens.auth.PatientLoginViewModelFactory
import com.example.medtrack.ui.screens.auth.RegisterViewModel
import com.example.medtrack.ui.screens.auth.RegisterViewModelFactory
import com.example.medtrack.ui.screens.auth.SelectRoleScreen
import com.example.medtrack.ui.screens.auth.SessionViewModel
import com.example.medtrack.ui.screens.auth.SessionViewModelFactory
import com.example.medtrack.ui.screens.home.DashboardRoute
import com.example.medtrack.ui.screens.notifications.NotificationScreen
import com.example.medtrack.ui.screens.patients.AddPatientScreen
import com.example.medtrack.ui.screens.patients.AddPatientViewModel
import com.example.medtrack.ui.screens.patients.CaregiverPatientsScreen
import com.example.medtrack.ui.screens.patients.ConnectedCaregiver
import com.example.medtrack.ui.screens.patients.EditPatientProfileScreen
import com.example.medtrack.ui.screens.patients.PatientDetailsData
import com.example.medtrack.ui.screens.patients.PatientDetailsScreen
import com.example.medtrack.ui.screens.patients.PatientDetailViewModel
import com.example.medtrack.ui.screens.patients.PatientFormData
import com.example.medtrack.ui.screens.patients.PatientScheduleItem
import com.example.medtrack.ui.screens.patients.PatientListViewModel
import com.example.medtrack.ui.screens.patients.PatientVerifyAgeScreen
import com.example.medtrack.ui.screens.profile.CaregiverProfileRoute
import com.example.medtrack.ui.screens.profile.EditCaregiverProfileScreen
import com.example.medtrack.ui.screens.profile.PatientProfileScreen
import com.example.medtrack.ui.screens.shared.CaregiverSharedScreen
import com.example.medtrack.ui.screens.shared.CaregiverSharedViewModel
import com.example.medtrack.ui.screens.shared.PatientSharedScreen
import com.example.medtrack.ui.screens.splash.SplashScreen
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.medtrack.repository.ManagedMedicationRepository
import com.example.medtrack.ui.screens.patients.AddScheduleScreen
import com.example.medtrack.ui.screens.patients.AddDailyMedicationViewModel
import androidx.compose.runtime.remember

@Composable
fun MedTrackNavigation() {
    val application =
        LocalContext.current.applicationContext as MedTrackApplication

    val authRepository = application.authRepository

    val appViewModel: AppViewModel = viewModel(
        factory = remember(authRepository) {
            AppViewModelFactory(authRepository)
        }
    )

    val uiState by appViewModel.uiState.collectAsStateWithLifecycle()

    when (val state = uiState) {
        is AppUiState.CheckingSession -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.errorMessage ?: "Loading...")

                if (state.errorMessage != null) {
                    TextButton(
                        onClick = appViewModel::retryRestoreSession
                    ) {
                        Text("Retry")
                    }
                }
            }
        }

        AppUiState.SignedOut -> {
            key(null) {
                MedTrackGraph(
                    application = application,
                    authRepository = authRepository,
                    user = null
                )
            }
        }

        is AppUiState.SignedIn -> {
            key(state.user.id, state.user.role) {
                MedTrackGraph(
                    application = application,
                    authRepository = authRepository,
                    user = state.user
                )
            }
        }
    }
}

@Composable
private fun MedTrackGraph(
    application: MedTrackApplication,
    authRepository: AuthRepository,
    user: AuthUser?
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    var notificationsAllowed by remember {
        mutableStateOf(areNotificationsEnabled(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = areNotificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val caregiverRoutes = listOf(
        NavRoute.CaregiverHome.route,
        NavRoute.Patient.route,
        NavRoute.CaregiverShared.route,
        NavRoute.CaregiverProfile.route
    )

    val patientRoutes = listOf(
        NavRoute.PatientHome.route,
        NavRoute.PatientShared.route,
        NavRoute.PatientProfile.route
    )

    val onCaregiverTab: (Int) -> Unit = { index ->
        caregiverRoutes.getOrNull(index)?.let { route ->
            navController.openTab(
                route,
                NavRoute.CaregiverHome.route
            )
        }
    }

    val onPatientTab: (Int) -> Unit = { index ->
        patientRoutes.getOrNull(index)?.let { route ->
            navController.openTab(
                route,
                NavRoute.PatientHome.route
            )
        }
    }

    val startRoute = if (user == null) {
        NavRoute.Splash.route
    } else {
        resolveAuthenticatedRoute(
            user.role,
            LastVisitedPage.DASHBOARD
        )
    }

    NavHost(
        navController = navController,
        startDestination = startRoute
    ) {
        if (user == null) {
            composable(NavRoute.Splash.route) {
                SplashScreen(
                    onGetStartedClick = {
                        navController.navigate(
                            NavRoute.RoleSelection.route
                        ) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(NavRoute.RoleSelection.route) {
                SelectRoleScreen(
                    onConfirm = { role ->
                        val route =
                            if (role == UserRole.CAREGIVER) {
                                NavRoute.CaregiverLogin.route
                            } else {
                                NavRoute.PatientLogin.route
                            }

                        navController.navigate(route) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(NavRoute.CaregiverLogin.route) {
                val model: LoginViewModel = viewModel(
                    factory = remember(authRepository) {
                        LoginViewModelFactory(authRepository)
                    }
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                CaregiverLoginScreen(
                    uiState = state,
                    onEmailChanged = model::onEmailChanged,
                    onPasswordChanged = model::onPasswordChanged,
                    onLoginClick = model::login,
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onSignUpClick = {
                        navController.navigate(
                            NavRoute.CaregiverRegister.route
                        ) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(NavRoute.CaregiverRegister.route) {
                val model: RegisterViewModel = viewModel(
                    factory = remember(authRepository) {
                        RegisterViewModelFactory(authRepository)
                    }
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                CaregiverRegisterScreen(
                    uiState = state,
                    onEmailChanged = model::onEmailChanged,
                    onPasswordChanged = model::onPasswordChanged,
                    onConfirmPasswordChanged =
                        model::onConfirmPasswordChanged,
                    onSignUpClick = model::register,
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onLoginClick = {
                        navController.popBackStack()
                    }
                )
            }

            composable(NavRoute.PatientLogin.route) {
                val model: PatientLoginViewModel = viewModel(
                    factory = remember(authRepository) {
                        PatientLoginViewModelFactory(
                            authRepository = authRepository,
                            deviceId = application.patientDeviceId
                        )
                    }
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                PatientLoginScreen(
                    uiState = state,
                    onCodeChanged = model::onCodeChanged,
                    onAgeChanged = model::onAgeChanged,
                    onEnterClick = model::onEnterClick,
                    onDialogDismissed = model::onDialogDismissed,
                    onLoginClick = model::login,
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }

            // Rute Verifikasi Umur Pasien (dijalankan saat masih logged out:
            // kode + umur diverifikasi sebelum sesi pasien dibuat).
            composable(NavRoute.PatientVerifyAge.route) { backStackEntry ->
                // VM yang sama dengan layar login pasien, supaya kode yang
                // sudah diketik tetap ada saat verifikasi umur dijalankan.
                val loginEntry = remember(backStackEntry) {
                    navController.getBackStackEntry(NavRoute.PatientLogin.route)
                }
                val model: PatientLoginViewModel = viewModel(
                    viewModelStoreOwner = loginEntry,
                    factory = remember(authRepository) {
                        PatientLoginViewModelFactory(
                            authRepository = authRepository,
                            deviceId = application.patientDeviceId
                        )
                    }
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                PatientVerifyAgeScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onVerifySuccess = { age ->
                        // simpan umur
                        model.onAgeChanged(age)

                        // kirim kode dan umur ke backend
                        model.login()
                    }
                )

                // menampilkan pesan jika verifikasi gagal.
                LaunchedEffect(state.loginError) {
                    state.loginError?.let { message ->
                        Toast.makeText(
                            context,
                            message,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        } else if (user.role == UserRole.CAREGIVER) {
            composable(NavRoute.EditCaregiverProfile.route) {
                EditCaregiverProfileScreen(
                    user = user,
                    repository = application.localDataRepository,
                    onBackClick = { navController.popBackStack() }
                )
            }
            composable(NavRoute.Patient.route) {
                var showShareModal by remember { mutableStateOf(false) }
                var selectedPatientIds by remember { mutableStateOf<List<String>>(emptyList()) }
                val patientListModel: PatientListViewModel = viewModel(
                    key = "patient-list-${user.id}",
                    factory = remember(
                        application.patientRepository,
                        application.sharingRepository
                    ) {
                        PatientListViewModel.Factory(
                            repository = application.patientRepository,
                            sharingRepository = application.sharingRepository
                        )
                    }
                )

                val dummyCaregivers = remember {
                    listOf(
                        ConnectedCaregiver("1", "Dalton"),
                        ConnectedCaregiver("2", "Anya"),
                        ConnectedCaregiver("3", "Daniel"),
                        ConnectedCaregiver("4", "Kelly"),
                        ConnectedCaregiver("5", "James"),
                        ConnectedCaregiver("6", "Smith"),
                        ConnectedCaregiver("7", "Callum"),
                        ConnectedCaregiver("8", "Jayson"),
                        ConnectedCaregiver("9", "Maddie"),
                    )
                }

                val patientListState by patientListModel.uiState
                    .collectAsStateWithLifecycle()

                CaregiverPatientsScreen(
                    onItemSelected = onCaregiverTab,

                    onAddPatientClick = {
                        navController.navigate(NavRoute.AddPatient.route)
                    },

                    onDeletePatients = { patientIds ->
                        patientListModel.deletePatients(patientIds)
                    },

                    onSharePatients = { patientIds ->
                        selectedPatientIds = patientIds.toList()
                        showShareModal = true
                    },

                    onPatientClick = { patientId ->
                        navController.navigate(NavRoute.PatientDetail.createRoute(patientId))
                    },

                    onNotificationClick = {
                        navController.navigate(NavRoute.Notifications.route) {
                            launchSingleTop = true
                        }
                    },

                    state = patientListState
                )
                if (showShareModal) {
                    SharePatientModal(
                        caregivers = dummyCaregivers,
                        onDismiss = { showShareModal = false },
                        onSend = { caregiverIds ->
                            // TODO nanti: kirim ke backend
                            // POST /sharing/share { patientIds: selectedPatientIds, caregiverIds: caregiverIds }
                            Toast.makeText(
                                context,
                                "Shared to ${caregiverIds.size} caregiver(s)",
                                Toast.LENGTH_SHORT
                            ).show()
                            showShareModal = false
                        }
                    )
                }
            }

            composable(NavRoute.AddPatient.route) {
                val addPatientModel: AddPatientViewModel = viewModel(
                    factory = remember(application.patientRepository) {
                        AddPatientViewModel.Factory(
                            application.patientRepository
                        )
                    }
                )

                val addPatientState by addPatientModel.uiState
                    .collectAsStateWithLifecycle()

                // menampilkan form add patient
                AddPatientScreen(
                    uiState = addPatientState,
                    onNameChanged = addPatientModel::onNameChanged,
                    onGenderChanged = addPatientModel::onGenderChanged,
                    onAgeChanged = addPatientModel::onAgeChanged,
                    onEmergencyContactNameChanged =
                        addPatientModel::onEmergencyContactNameChanged,
                    onCountryCodeChanged = addPatientModel::onCountryCodeChanged,
                    onPhoneChanged = addPatientModel::onPhoneChanged,
                    onMedicalNotesChanged = addPatientModel::onMedicalNotesChanged,
                    onBackClick = { navController.popBackStack() },
                    onAddPatient = addPatientModel::submit
                )

                // jika berhasil disimpan, state kembali ke halaman patients
                LaunchedEffect(addPatientState.isSaved) {
                    if (addPatientState.isSaved) {
                        navController.popBackStack()
                    }
                }

                // menampilkan pesan jika penyimpanan gagal.
                LaunchedEffect(addPatientState.errorMessage) {
                    addPatientState.errorMessage?.let { message ->
                        Toast.makeText(
                            context,
                            message,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            // RUTE PATIENT DETAIL (Diperbarui untuk navigasi ke Edit)
            composable(
                route = NavRoute.PatientDetail.route,
                arguments = listOf(navArgument("patientId") { type = NavType.StringType })
            ) { backStackEntry ->
                val patientId = backStackEntry.arguments?.getString("patientId")
                val currentPatientId = patientId ?: ""

                // Data pasien asli dari database lokal + kode klaim dari backend.
                val detailModel: PatientDetailViewModel = viewModel(
                    key = currentPatientId,
                    factory = remember(application.patientRepository, currentPatientId) {
                        PatientDetailViewModel.Factory(
                            patientId = currentPatientId,
                            repository = application.patientRepository
                        )
                    }
                )
                val detailState by detailModel.uiState.collectAsStateWithLifecycle()

                // balik dari Edit Profile -> muat ulang data pasien
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    detailModel.refresh()
                }

                // Jadwal obat pasien dari backend; muat ulang saat data berubah.
                val dataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()
                var patientMedications by remember(currentPatientId) {
                    mutableStateOf<List<PatientScheduleItem>>(emptyList())
                }
                LaunchedEffect(currentPatientId, dataVersion) {
                    if (currentPatientId.isBlank()) return@LaunchedEffect
                    try {
                        patientMedications = BackendApi.getMedications(currentPatientId)
                            .map { item ->
                                val obj = item.jsonObject
                                val time = obj["time"]?.jsonPrimitive?.content
                                PatientScheduleItem(
                                    id = obj["id"]!!.jsonPrimitive.content,
                                    medicineName = obj["name"]?.jsonPrimitive?.content ?: "",
                                    dosage = obj["dosage"]?.jsonPrimitive?.content ?: "",
                                    dosageForm = "",
                                    intakeTiming = time ?: "",
                                    selectedDays = (0..6).toSet(),
                                    reminderTimes = listOfNotNull(time)
                                )
                            }
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        // backend mati -> daftar tetap kosong, popup offline lewat layar lain
                    }
                }

                val loadedPatient = detailState.patient
                PatientDetailsScreen(
                    patient = PatientDetailsData(
                        name = loadedPatient?.name.orEmpty(),
                        gender = loadedPatient?.gender.orEmpty(),
                        age = loadedPatient?.age ?: 0,
                        emergencyContactName = loadedPatient?.emergencyContactName.orEmpty(),
                        emergencyContactNumber = loadedPatient?.emergencyContact.orEmpty(),
                        medicalNotes = loadedPatient?.medicalNotes.orEmpty()
                    ),
                    schedules = patientMedications,
                    claimCode = detailState.claimCode,
                    onRetryClaimCode = detailModel::loadClaimCode,
                    onBackClick = { navController.popBackStack() },
                    onEditProfileClick = {
                        navController.navigate(NavRoute.EditPatientProfile.createRoute(currentPatientId))
                    },
                    onAddScheduleClick = {
                        navController.navigate(NavRoute.AddSchedule.createRoute(currentPatientId))
                    }
                )
            }

            composable(NavRoute.Notifications.route) {
                NotificationScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(
                route = NavRoute.AddSchedule.route,
                arguments = listOf(
                    navArgument("patientId") {
                        type = NavType.StringType
                    }
                )
            ) { entry ->
                val patientId = entry.arguments
                    ?.getString("patientId")
                    .orEmpty()

                val factory = remember(patientId) {
                    val repository = ManagedMedicationRepository()

                    viewModelFactory {
                        initializer {
                            AddDailyMedicationViewModel(
                                patientId = patientId,
                                repository = repository
                            )
                        }
                    }
                }

                val model: AddDailyMedicationViewModel =
                    viewModel(factory = factory)
                val state by model.state.collectAsStateWithLifecycle()

                LaunchedEffect(state.saved) {
                    if (state.saved) {
                        navController.popBackStack()
                    }
                }

                // tampilkan error simpan
                LaunchedEffect(state.error) {
                    state.error?.let { message ->
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }

                // form tambah jadwal
                AddScheduleScreen(
                    onBackClick = { navController.popBackStack() },
                    onSaveSchedule = { schedule ->
                        model.save(
                            schedule.medicineName,
                            schedule.dosage,
                            schedule.reminderTimes.firstOrNull { it != "Set time" }.orEmpty()
                        )
                    }
                )
            }


            // RUTE EDIT PATIENT PROFILE (BARU)
            composable(
                route = NavRoute.EditPatientProfile.route,
                arguments = listOf(navArgument("patientId") { type = NavType.StringType })
            ) { backStackEntry ->
                val editPatientId = backStackEntry.arguments?.getString("patientId") ?: ""
                val editScope = rememberCoroutineScope()

                // Data pasien asli dari database (backend dulu, fallback lokal).
                var editFormData by remember { mutableStateOf<PatientFormData?>(null) }
                LaunchedEffect(editPatientId) {
                    val patient = application.patientRepository.getPatient(editPatientId)
                    editFormData = PatientFormData(
                        name = patient?.name.orEmpty(),
                        gender = patient?.gender ?: "Not specified",
                        age = patient?.age ?: 0,
                        emergencyContactName = patient?.emergencyContactName.orEmpty(),
                        emergencyContact = patient?.emergencyContact.orEmpty(),
                        medicalNotes = patient?.medicalNotes.orEmpty()
                    )
                }

                var pendingSave by remember { mutableStateOf<PatientFormData?>(null) }
                val backendOffline by BackendApi.offline.collectAsState()
                if (backendOffline) {
                    OfflinePopup(
                        onRetry = {
                            BackendApi.offline.value = false
                            pendingSave?.let { data ->
                                editScope.launch {
                                    try {
                                        application.patientRepository.updatePatient(
                                            patientId = editPatientId,
                                            emergencyContactName = data.emergencyContactName,
                                            name = data.name,
                                            age = data.age,
                                            emergencyContact = data.emergencyContact,
                                            gender = data.gender,
                                            medicalNotes = data.medicalNotes
                                        )
                                        navController.popBackStack()
                                    } catch (exception: CancellationException) {
                                        throw exception
                                    } catch (exception: Exception) {
                                        BackendApi.offline.value = true
                                    }
                                }
                            }
                        },
                        onUseDummy = {
                            BackendApi.offline.value = false
                            navController.popBackStack()
                        }
                    )
                }

                val loadedForm = editFormData
                if (loadedForm != null) {
                    EditPatientProfileScreen(
                        initialData = loadedForm,
                        onBackClick = { navController.popBackStack() },
                        onSave = { updatedData ->
                            pendingSave = updatedData
                            editScope.launch {
                                try {
                                    application.patientRepository.updatePatient(
                                        patientId = editPatientId,
                                        emergencyContactName = updatedData.emergencyContactName,
                                        name = updatedData.name,
                                        age = updatedData.age,
                                        emergencyContact = updatedData.emergencyContact,
                                        gender = updatedData.gender,
                                        medicalNotes = updatedData.medicalNotes
                                    )
                                    navController.popBackStack()
                                } catch (exception: CancellationException) {
                                    throw exception
                                } catch (exception: Exception) {
                                    BackendApi.offline.value = true
                                }
                            }
                        }
                    )
                }
            }

            composable(NavRoute.CaregiverShared.route) {
                val sharedViewModel: CaregiverSharedViewModel = viewModel(
                    factory = remember(application.sharingRepository) {
                        CaregiverSharedViewModel.Factory(
                            application.sharingRepository
                        )
                    }
                )
                val sharedUiState by sharedViewModel.uiState.collectAsStateWithLifecycle()

                CaregiverSharedScreen(
                    uiState = sharedUiState,
                    onSearchQueryChanged = sharedViewModel::onSearchQueryChanged,
                    onTabSelected = sharedViewModel::onTabSelected,
                    onRefresh = sharedViewModel::refresh,
                    onSendConnectionRequest = sharedViewModel::sendConnectionRequest,
                    onAcceptConnectionRequest = sharedViewModel::acceptConnectionRequest,
                    onDeclineConnectionRequest = sharedViewModel::declineConnectionRequest,
                    onDisconnect = sharedViewModel::disconnect,
                    onSharePatient = sharedViewModel::sharePatient,
                    onItemSelected = onCaregiverTab,
                    onNotificationClick = {
                        navController.navigate(NavRoute.Notifications.route) { launchSingleTop = true }
                    }
                )
            }

            composable(NavRoute.CaregiverHome.route) {
                DashboardLeaveHandler()

                DashboardRoute(
                    user = user,
                    repository = application.localDataRepository,
                    onItemSelected = onCaregiverTab
                )
            }

            composable(NavRoute.CaregiverProfile.route) {
                val model: SessionViewModel = viewModel(
                    factory = remember(authRepository) {
                        SessionViewModelFactory(authRepository)
                    }
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                if (state.showLogoutDialog) {
                    LogoutConfirmDialog(
                        onCancel = model::cancelLogout,
                        onConfirm = model::logout,
                        isLoggingOut = state.isLoggingOut || state.isLoggedOut
                    )
                }

                LaunchedEffect(state.logoutError) {
                    state.logoutError?.let { message ->
                        Toast.makeText(
                            context,
                            message,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                CaregiverProfileRoute(
                    user = user,
                    repository = application.localDataRepository,
                    onItemSelected = { index ->
                        if (!state.isLoggingOut && !state.isLoggedOut) {
                            onCaregiverTab(index)
                        }
                    },
                    onLogoutClick = model::requestLogout,

                    onEditProfileClick = {
                        if (!state.isLoggingOut && !state.isLoggedOut) {
                            navController.navigate(
                                NavRoute.EditCaregiverProfile.route
                            ) {
                                launchSingleTop = true
                            }
                        }
                    },
                    canInteract = !state.isLoggingOut && !state.isLoggedOut
                )
            }
        } else {
            composable(NavRoute.PatientShared.route) {
                // Caregiver yang mengelola pasien ini, dari backend (device binding).
                val patientSharedUser by authRepository.currentUser.collectAsStateWithLifecycle()
                var sharedCaregivers by remember(patientSharedUser?.id) {
                    mutableStateOf<List<CaregiverSearchResult>>(emptyList())
                }
                // muat ulang saat data berubah
                val sharedDataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()
                LaunchedEffect(patientSharedUser?.id, sharedDataVersion) {
                    patientSharedUser?.let { patient ->
                        sharedCaregivers = PatientAuthApi.getMyCaregivers(
                            patientId = patient.id,
                            deviceId = application.patientDeviceId
                        )
                    }
                }

                PatientSharedScreen(
                    caregivers = sharedCaregivers,
                    onItemSelected = onPatientTab
                )
            }

            composable(NavRoute.PatientHome.route) {
                DashboardLeaveHandler()

                val patientMedsFlow = remember(user) {
                    flow {
                        emit(application.patientAlarmSchedules.refresh(user))
                    }
                }

                DashboardRoute(
                    user = user,
                    repository = application.localDataRepository,
                    remoteSchedules = patientMedsFlow,
                    onItemSelected = onPatientTab
                )
            }


            composable(NavRoute.PatientProfile.route) {
                val model: SessionViewModel = viewModel(
                    factory = remember(authRepository) {
                        SessionViewModelFactory(authRepository)
                    }
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                // Profil pasien asli dari backend (device binding, bukan token).
                val patientUser by authRepository.currentUser.collectAsStateWithLifecycle()
                var profileData by remember(patientUser?.id) {
                    mutableStateOf<PatientProfileData?>(null)
                }
                // muat ulang saat data berubah
                val profileDataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()
                LaunchedEffect(patientUser?.id, profileDataVersion) {
                    patientUser?.let { patient ->
                        try {
                            profileData = PatientAuthApi.getMe(
                                patientId = patient.id,
                                deviceId = application.patientDeviceId
                            )
                            if (profileData == null) {
                                Toast.makeText(
                                    context,
                                    "Gagal memuat profil dari server.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } catch (exception: PatientMedicationAccessDenied) {
                            // device tidak dikenal (reinstall/clear data), logout biar klaim kode baru
                            Toast.makeText(
                                context,
                                "Perangkat tidak dikenali. Minta kode baru dari caregiver.",
                                Toast.LENGTH_LONG
                            ).show()
                            model.requestLogout()
                            model.logout()
                        }
                    }
                }

                // Menampilkan popup konfirmasi logout.
                if (state.showLogoutDialog) {
                    LogoutConfirmDialog(
                        onCancel = model::cancelLogout,
                        onConfirm = model::logout,
                        isLoggingOut = state.isLoggingOut || state.isLoggedOut
                    )
                }

                // Menampilkan pesan jika logout gagal.
                LaunchedEffect(state.logoutError) {
                    state.logoutError?.let { message ->
                        Toast.makeText(
                            context,
                            message,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                PatientProfileScreen(
                    selectedIndex = 2,
                    patientName = profileData?.name ?: patientUser?.name ?: "Patient",
                    age = profileData?.age ?: 0,
                    emergencyContact = profileData?.emergencyContact ?: "",
                    medicalNotes = profileData?.medicalNotes ?: "",
                    onItemSelected = { index ->
                        if (
                            !state.isLoggingOut &&
                            !state.isLoggedOut
                        ) {
                            onPatientTab(index)
                        }
                    },
                    onLogoutClick = model::requestLogout
                )
            }
        }
    }
    if (user != null && !notificationsAllowed) {
        NotificationPermissionModal(
            onAllowClick = {
                openAppNotificationSettings(context)
            }
        )
    }
}

private fun NavHostController.openTab(
    route: String,
    homeRoute: String
) {
    if (currentDestination?.route == route) {
        return
    }

    navigate(route) {
        popUpTo(homeRoute) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}