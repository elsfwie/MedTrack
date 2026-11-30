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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.example.medtrack.ui.app.AppUiState
import com.example.medtrack.ui.app.AppViewModel
import com.example.medtrack.ui.app.AppViewModelFactory
import com.example.medtrack.ui.components.DashboardLeaveHandler
import com.example.medtrack.ui.components.LogoutConfirmDialog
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
import com.example.medtrack.ui.screens.patients.AddScheduleScreen
import com.example.medtrack.ui.screens.patients.CaregiverPatientsScreen
import com.example.medtrack.ui.screens.patients.ConnectedCaregiver
import com.example.medtrack.ui.screens.patients.EditPatientProfileScreen
import com.example.medtrack.ui.screens.patients.PatientDetailsData
import com.example.medtrack.ui.screens.patients.PatientDetailsScreen
import com.example.medtrack.ui.screens.patients.PatientDetailViewModel
import com.example.medtrack.ui.screens.patients.PatientFormData
import com.example.medtrack.ui.screens.patients.PatientListViewModel
import com.example.medtrack.ui.screens.patients.PatientVerifyAgeScreen
import com.example.medtrack.ui.screens.profile.CaregiverProfileRoute
import com.example.medtrack.ui.screens.profile.EditCaregiverProfileScreen
import com.example.medtrack.ui.screens.profile.PatientProfileScreen
import com.example.medtrack.ui.screens.shared.CaregiverSharedScreen
import com.example.medtrack.ui.screens.shared.CaregiverSharedViewModel
import com.example.medtrack.ui.screens.shared.PatientSharedScreen
import com.example.medtrack.ui.screens.splash.SplashScreen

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

    var patientSchedules by remember {
        mutableStateOf<Map<String, List<com.example.medtrack.ui.screens.patients.PatientScheduleItem>>>(emptyMap())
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

                // jika sudah memasukkan token, ke verify age
                LaunchedEffect(state.showAgeDialog) {
                    if (state.showAgeDialog) {
                        navController.navigate(
                            NavRoute.PatientVerifyAge.route
                        ) {
                            launchSingleTop = true
                        }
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
                    schedules = patientSchedules[currentPatientId].orEmpty(),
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

            // ROUTE ADD SCHEDULE
            composable(
                route = NavRoute.AddSchedule.route,
                arguments = listOf(
                    navArgument("patientId") {
                        type = NavType.StringType
                    }
                )
            ) { backStackEntry ->

                // Mengambil ID pasien dari navigation argument.
                val patientId = backStackEntry.arguments?.getString("patientId")
                val currentPatientId = patientId ?: ""

                AddScheduleScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onSaveSchedule = { newSchedule ->
                        val existing = patientSchedules[currentPatientId].orEmpty()
                        patientSchedules = patientSchedules + (currentPatientId to (existing + newSchedule))
                        navController.popBackStack()
                    }
                )
            }

            // RUTE EDIT PATIENT PROFILE (BARU)
            composable(
                route = NavRoute.EditPatientProfile.route,
                arguments = listOf(navArgument("patientId") { type = NavType.StringType })
            ) { backStackEntry ->
                // Data dummy (Nanti diambil dari ViewModel berdasarkan patientId)
                val dummyInitialData = PatientFormData(
                    name = "Anna",
                    gender = "Female",
                    age = 79,
                    emergencyContactName = "Jane Doe",
                    emergencyContact = "+62 81234516382",
                    medicalNotes = "has a seafood allergy—specifically to shrimp—and I cannot take any medication that contains amoxicillin. Also allergic to peanuts and dust."
                )

                EditPatientProfileScreen(
                    initialData = dummyInitialData,
                    onBackClick = { navController.popBackStack() },
                    onSave = { updatedData ->
                        // TODO: Panggil ViewModel untuk update data ke backend/database
                        // Jika berhasil, kembali ke halaman detail
                        navController.popBackStack()
                    }
                )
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
            // Rute Verifikasi Umur Pasien
            composable(NavRoute.PatientVerifyAge.route) {
                val model: PatientLoginViewModel = viewModel(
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

            composable(NavRoute.PatientShared.route) {
                PatientSharedScreen(onItemSelected = onPatientTab)
            }

            composable(NavRoute.PatientHome.route) {
                DashboardLeaveHandler()

                DashboardRoute(
                    user = user,
                    repository = application.localDataRepository,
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