package com.example.medtrack.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.medtrack.ui.components.DashboardLeaveHandler
import com.example.medtrack.ui.components.LogoutConfirmDialog
import com.example.medtrack.ui.components.SharePatientModal
import com.example.medtrack.ui.screens.auth.CaregiverLoginScreen
import com.example.medtrack.ui.screens.auth.CaregiverRegisterScreen
import com.example.medtrack.ui.screens.auth.LoginViewModel
import com.example.medtrack.ui.screens.auth.PatientLoginScreen
import com.example.medtrack.ui.screens.auth.PatientLoginViewModel
import com.example.medtrack.ui.screens.auth.RegisterViewModel
import com.example.medtrack.ui.screens.auth.SelectRoleScreen
import com.example.medtrack.ui.screens.auth.SessionViewModel
import com.example.medtrack.ui.screens.home.DashboardRoute
import com.example.medtrack.ui.screens.notifications.ConnectionRequestNotification
import com.example.medtrack.ui.screens.notifications.NotificationScreen
import com.example.medtrack.ui.screens.patients.AddPatientScreen
import com.example.medtrack.ui.screens.patients.AddPatientViewModel
import com.example.medtrack.ui.screens.patients.CaregiverPatientsScreen
import com.example.medtrack.ui.screens.patients.ConnectedCaregiver
import com.example.medtrack.ui.screens.patients.EditPatientProfileScreen
import com.example.medtrack.ui.screens.patients.PatientDetailsData
import com.example.medtrack.ui.screens.patients.PatientDetailsScreen
import com.example.medtrack.ui.screens.patients.PatientDetailViewModel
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
import com.example.medtrack.ui.screens.patients.AddScheduleScreen
import com.example.medtrack.ui.screens.patients.AddDailyMedicationViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.medtrack.ui.screens.patients.EditPatientProfileViewModel
import com.example.medtrack.reminder.platform.ReminderOpenRequest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun MedTrackNavigation(
    pendingReminderOpen: ReminderOpenRequest? = null,
    onConsumeReminderOpen: () -> Unit = {}
) {
    val application =
        LocalContext.current.applicationContext as MedTrackApplication

    val authRepository = application.authRepository

    val appViewModel: AppViewModel = hiltViewModel()

    val uiState by appViewModel.uiState.collectAsStateWithLifecycle()

    // Jika status SignedOut dan ada request notifikasi, consume supaya tidak nyangkut
    LaunchedEffect(uiState, pendingReminderOpen) {
        if (uiState is AppUiState.SignedOut && pendingReminderOpen != null) {
            onConsumeReminderOpen()
        }
    }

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
                    user = state.user,
                    pendingReminderOpen = pendingReminderOpen,
                    onConsumeReminderOpen = onConsumeReminderOpen
                )
            }
        }
    }
}

@Composable
private fun MedTrackGraph(
    application: MedTrackApplication,
    authRepository: AuthRepository,
    user: AuthUser?,
    pendingReminderOpen: ReminderOpenRequest? = null,
    onConsumeReminderOpen: () -> Unit = {}
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    var notificationsAllowed by remember {
        mutableStateOf(areNotificationsEnabled(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(user, pendingReminderOpen) {
        val request = pendingReminderOpen ?: return@LaunchedEffect
        if (user == null) return@LaunchedEffect

        try {
            // 2. Verifikasi pemilik aktif
            if (request.key.ownerId != user.id) {
                return@LaunchedEffect
            }

            // 3. Baca jadwal terbaru dari ReminderRepository
            val candidate = application.reminderRepository.getReminder(request.key.scheduleId)

            // 4. Verifikasi keberadaan, akses owner, & kecocokan occurrence
            val isValidOccurrence = candidate != null &&
                    candidate.key.ownerId == user.id &&
                    (request.triggerAtMillis <= 0L || candidate.triggerAtMillis == request.triggerAtMillis)

            if (isValidOccurrence) {
                // 5. Navigasi ke tujuan yang disepakati
                val targetRoute = if (user.role == UserRole.CAREGIVER) {
                    NavRoute.CaregiverHome.route
                } else {
                    NavRoute.PatientHome.route
                }

                navController.navigate(targetRoute) {
                    launchSingleTop = true
                }
            }
        } finally {
            // 6. Selalu consume request setelah diproses
            onConsumeReminderOpen()
        }
    }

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

    var incomingConnectionCount by remember(user?.id) { mutableStateOf(0) }
    var unseenAcceptedCount by remember(user?.id) { mutableStateOf(0) }
    val unseenAcceptedIds = remember(user?.id) { mutableSetOf<String>() }
    val caregiverDataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()

    LaunchedEffect(user?.id, user?.role, caregiverDataVersion) {
        val currentCaregiver = user ?: return@LaunchedEffect
        if (currentCaregiver.role != UserRole.CAREGIVER) return@LaunchedEffect
        val notifPrefs = context.getSharedPreferences(
            "caregiver_popup_notif_seen",
            android.content.Context.MODE_PRIVATE
        )
        val incomingKey = "notified_incoming_${currentCaregiver.id}"
        val acceptedKey = "notified_accepted_${currentCaregiver.id}"
        val acceptedBaselineKey = "accepted_baseline_${currentCaregiver.id}"

        while (true) {
            try {
                if (!BackendApi.useDummy && !BackendApi.token.isNullOrBlank()) {
                    val connections = application.sharingRepository.getConnections()
                    incomingConnectionCount = connections.received.size

                    val notifiedIncoming =
                        notifPrefs.getStringSet(incomingKey, emptySet())?.toMutableSet()
                            ?: mutableSetOf()
                    val newIncoming = connections.received.filter { it.connectionId !in notifiedIncoming }
                    if (newIncoming.isNotEmpty()) {
                        newIncoming.forEach { request ->
                            notifiedIncoming += request.connectionId
                            ConnectionRequestNotification.show(
                                context = context,
                                connectionId = request.connectionId,
                                caregiverName = request.name
                            )
                        }
                        notifPrefs.edit().putStringSet(incomingKey, notifiedIncoming).apply()
                    }

                    val outgoingAccepted = connections.connected.filter { !it.isIncoming }
                    val notifiedAccepted =
                        notifPrefs.getStringSet(acceptedKey, emptySet())?.toMutableSet()
                            ?: mutableSetOf()
                    val hasAcceptedBaseline = notifPrefs.getBoolean(acceptedBaselineKey, false)
                    if (!hasAcceptedBaseline) {
                        notifiedAccepted.addAll(outgoingAccepted.map { it.connectionId })
                        notifPrefs.edit()
                            .putStringSet(acceptedKey, notifiedAccepted)
                            .putBoolean(acceptedBaselineKey, true)
                            .apply()
                    } else {
                        val newAccepted =
                            outgoingAccepted.filter { it.connectionId !in notifiedAccepted }
                        if (newAccepted.isNotEmpty()) {
                            newAccepted.forEach { accepted ->
                                notifiedAccepted += accepted.connectionId
                                unseenAcceptedIds += accepted.connectionId
                                ConnectionRequestNotification.showAccepted(
                                    context = context,
                                    connectionId = accepted.connectionId,
                                    caregiverName = accepted.name
                                )
                            }
                            notifPrefs.edit().putStringSet(acceptedKey, notifiedAccepted).apply()
                            unseenAcceptedCount = unseenAcceptedIds.size
                        }
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // abaikan sementara saat polling
            }
            kotlinx.coroutines.delay(5_000L)
        }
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
                val model: LoginViewModel = hiltViewModel()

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
                    },
                    // login google
                    onGoogleClick = { model.loginWithGoogle(context) }
                )
            }

            composable(NavRoute.CaregiverRegister.route) {
                val model: RegisterViewModel = hiltViewModel()
                // daftar lewat google
                val googleModel: LoginViewModel = hiltViewModel()
                val googleState by googleModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(googleState.loginError) {
                    googleState.loginError?.let {
                        Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                    }
                }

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
                    },
                    onGoogleClick = { googleModel.loginWithGoogle(context) }
                )
            }

            composable(NavRoute.PatientLogin.route) { backStackEntry ->
                val loginEntry = remember(backStackEntry) {
                    navController.getBackStackEntry(NavRoute.PatientLogin.route)
                }

                val model: PatientLoginViewModel = hiltViewModel(
                    viewModelStoreOwner = loginEntry
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                PatientLoginScreen(
                    uiState = state,
                    onCodeChanged = model::onCodeChanged,
                    onAgeChanged = model::onAgeChanged,
                    onEnterClick = {
                        if (model.onEnterClick()) {
                            navController.navigate(NavRoute.PatientVerifyAge.route) {
                                launchSingleTop = true
                            }
                        }
                    },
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

                val model: PatientLoginViewModel = hiltViewModel(
                    viewModelStoreOwner = loginEntry
                )

                val state by model.uiState.collectAsStateWithLifecycle()

                PatientVerifyAgeScreen(
                    isLoading = state.isLoading,
                    errorMessage = state.ageError ?: state.loginError,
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
                    onBackClick = { navController.popBackStack() }
                )
            }
            composable(NavRoute.Patient.route) {
                var showShareModal by remember { mutableStateOf(false) }
                var selectedPatientIds by remember { mutableStateOf<List<String>>(emptyList()) }
                val shareScope = rememberCoroutineScope()
                val patientListModel: PatientListViewModel = hiltViewModel(
                    key = "patient-list-${user.id}"
                )

                var connectedCaregivers by remember(user.id) {
                    mutableStateOf<List<ConnectedCaregiver>>(emptyList())
                }

                LaunchedEffect(showShareModal, caregiverDataVersion) {
                    try {
                        val connections = application.sharingRepository.getConnections()
                        connectedCaregivers = connections.connected.map {
                            ConnectedCaregiver(id = it.caregiverId, name = it.name)
                        }
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        // pakai daftar terakhir
                    }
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

                    hasNotificationBadge = incomingConnectionCount > 0 || unseenAcceptedCount > 0,
                    state = patientListState
                )
                if (showShareModal) {
                    SharePatientModal(
                        caregivers = connectedCaregivers,
                        onDismiss = { showShareModal = false },
                        onSend = { caregiverIds ->
                            val patientsToShare = selectedPatientIds.toList()
                            showShareModal = false
                            shareScope.launch {
                                var sharedCount = 0
                                var lastError: String? = null
                                for (patientId in patientsToShare) {
                                    for (caregiverId in caregiverIds) {
                                        try {
                                            application.sharingRepository.sharePatient(
                                                patientId = patientId,
                                                caregiverId = caregiverId
                                            )
                                            sharedCount += 1
                                        } catch (exception: CancellationException) {
                                            throw exception
                                        } catch (exception: Exception) {
                                            lastError = exception.message
                                        }
                                    }
                                }
                                if (sharedCount > 0) {
                                    BackendApi.dataVersion.value += 1
                                    Toast.makeText(
                                        context,
                                        "Shared to ${caregiverIds.size} caregiver(s)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        lastError ?: "Unable to share patient.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    )
                }
            }

            composable(NavRoute.AddPatient.route) {
                val addPatientModel: AddPatientViewModel = hiltViewModel()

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
                val detailModel: PatientDetailViewModel = hiltViewModel()
                val detailState by detailModel.uiState.collectAsStateWithLifecycle()

                // balik dari Edit Profile -> muat ulang data pasien
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    detailModel.refresh()
                }

                // Jadwal obat pasien dari penyimpanan lokal. Ini sumber kebenaran yang
                // SELALU ditulis saat caregiver menambah/mengubah jadwal (mode online
                // maupun dummy), sehingga tampilan detail langsung mengikuti input
                // caregiver tanpa perlu menunggu refresh dari backend.
                val localSchedules by remember(currentPatientId) {
                    application.patientScheduleRepository.observeSchedules(currentPatientId)
                }.collectAsStateWithLifecycle(initialValue = emptyList())

                val dataVersion by BackendApi.dataVersion.collectAsStateWithLifecycle()
                val isOnlineCaregiver = !BackendApi.useDummy && !BackendApi.token.isNullOrBlank()
                var backendMedications by remember(currentPatientId) {
                    mutableStateOf<List<PatientScheduleItem>>(emptyList())
                }
                var backendMedicationsLoaded by remember(currentPatientId) {
                    mutableStateOf(false)
                }
                val intakePrefs = remember(context) {
                    context.getSharedPreferences("schedule_intake_timing", android.content.Context.MODE_PRIVATE)
                }
                val detailScope = rememberCoroutineScope()
                var editingSchedule by remember(currentPatientId) {
                    mutableStateOf<PatientScheduleItem?>(null)
                }
                var isSavingScheduleEdit by remember(currentPatientId) {
                    mutableStateOf(false)
                }

                LaunchedEffect(currentPatientId, dataVersion, isOnlineCaregiver) {
                    if (currentPatientId.isBlank()) return@LaunchedEffect
                    if (!isOnlineCaregiver) return@LaunchedEffect
                    try {
                        // Backend menyimpan satu baris per jam minum, jadi beberapa
                        // baris dengan nama obat sama digabung lagi menjadi satu jadwal.
                        backendMedications = BackendApi.getMedications(currentPatientId)
                            .mapNotNull { item ->
                                val obj = item.jsonObject
                                val medId = obj["id"]?.jsonPrimitive?.contentOrNull
                                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                                val rawTime = obj["time"]?.jsonPrimitive?.contentOrNull
                                    ?.trim()
                                    ?.takeIf { it.isNotBlank() && it != "null" }
                                BackendMedicationRow(
                                    id = medId,
                                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    dosage = obj["dosage"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    time = rawTime?.let {
                                        if (it.length >= 5 && it[2] == ':') it.substring(0, 5) else it
                                    }
                                )
                            }
                            .groupBy { it.name.lowercase() to it.dosage }
                            .map { (_, rows) ->
                                val first = rows.first()
                                val savedForm = intakePrefs.getString("form_id_${first.id}", null)
                                    ?: intakePrefs.getString("form_${currentPatientId}_${first.name}", "").orEmpty()
                                val savedIntake = intakePrefs.getString("intake_id_${first.id}", null)
                                    ?: intakePrefs.getString("intake_${currentPatientId}_${first.name}", "").orEmpty()
                                val savedTimesRaw = intakePrefs.getString("times_${currentPatientId}_${first.name}", null)
                                val parsedSavedTimes = savedTimesRaw
                                    ?.split(",")
                                    ?.map { it.trim() }
                                    ?.filter { it.isNotEmpty() && it != "Set time" && it != "null" }
                                    ?.map { if (it.length >= 5 && it[2] == ':') it.substring(0, 5) else it }
                                    .orEmpty()
                                val backendTimes = rows.mapNotNull { it.time }.distinct().sorted()
                                val reminderTimes = backendTimes.ifEmpty { parsedSavedTimes }
                                val savedDaysRaw = intakePrefs.getString("days_id_${first.id}", null)
                                    ?: intakePrefs.getString("days_${currentPatientId}_${first.name}", null)
                                val savedDays = savedDaysRaw
                                    ?.split(",")
                                    ?.mapNotNull { it.trim().toIntOrNull() }
                                    ?.toSet()
                                    ?.takeIf { it.isNotEmpty() }
                                    ?: (0..6).toSet()

                                PatientScheduleItem(
                                    id = first.id,
                                    medicineName = first.name,
                                    dosage = first.dosage,
                                    dosageForm = savedForm,
                                    intakeTiming = savedIntake,
                                    selectedDays = savedDays,
                                    reminderTimes = reminderTimes
                                )
                            }
                        backendMedicationsLoaded = true
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        // backend mati -> gunakan jadwal lokal
                    }
                }

                val patientMedications = remember(
                    localSchedules,
                    backendMedications,
                    backendMedicationsLoaded,
                    isOnlineCaregiver
                ) {
                    if (isOnlineCaregiver && backendMedicationsLoaded) {
                        backendMedications
                    } else if (localSchedules.isNotEmpty()) {
                        localSchedules.map { schedule ->
                            val savedIntake = intakePrefs.getString("intake_id_${schedule.id}", null)
                                ?: intakePrefs.getString("intake_${currentPatientId}_${schedule.medicineName}", "").orEmpty()
                            PatientScheduleItem(
                                id = schedule.id,
                                medicineName = schedule.medicineName,
                                dosage = schedule.dose,
                                dosageForm = schedule.dosageForm,
                                intakeTiming = savedIntake,
                                // model lokal memakai 1..7 (Senin..Minggu), UI memakai 0..6
                                selectedDays = schedule.days.map { (it - 1).coerceIn(0, 6) }.toSet(),
                                reminderTimes = schedule.reminderTimes
                            )
                        }
                    } else {
                        backendMedications
                    }
                }

                val activeEditingSchedule = editingSchedule
                if (activeEditingSchedule != null) {
                    BackHandler(enabled = !isSavingScheduleEdit) {
                        editingSchedule = null
                    }

                    AddScheduleScreen(
                        initialSchedule = activeEditingSchedule,
                        isSaving = isSavingScheduleEdit,
                        onBackClick = {
                            if (!isSavingScheduleEdit) {
                                editingSchedule = null
                            }
                        },
                        onSaveSchedule = { updated ->
                            if (isSavingScheduleEdit) return@AddScheduleScreen
                            val validTimes = updated.reminderTimes
                                .map { it.trim() }
                                .filter { it != "Set time" && it.isNotBlank() }
                                .map { if (it.length >= 5 && it[2] == ':') it.substring(0, 5) else it }

                            if (validTimes.isEmpty()) {
                                Toast.makeText(context, "Please set a reminder time.", Toast.LENGTH_SHORT).show()
                                return@AddScheduleScreen
                            }

                            isSavingScheduleEdit = true
                            detailScope.launch {
                                try {
                                    if (isOnlineCaregiver) {
                                        BackendApi.updateMedication(
                                            medicationId = updated.id,
                                            name = updated.medicineName,
                                            dosage = updated.dosage,
                                            times = validTimes
                                        )
                                        // Sinkronkan juga salinan lokal bila ada
                                        val matchingLocal = localSchedules.firstOrNull { local ->
                                            local.id == updated.id || (
                                                local.medicineName.equals(
                                                    activeEditingSchedule.medicineName,
                                                    ignoreCase = true
                                                ) && local.dose == activeEditingSchedule.dosage
                                                )
                                        }
                                        if (matchingLocal != null) {
                                            runCatching {
                                                application.patientScheduleRepository.update(
                                                    scheduleId = matchingLocal.id,
                                                    draft = com.example.medtrack.model.PatientScheduleDraft(
                                                        medicineName = updated.medicineName,
                                                        dose = updated.dosage,
                                                        dosageForm = updated.dosageForm.ifBlank { matchingLocal.dosageForm },
                                                        days = updated.selectedDays.map { it + 1 }.toSet(),
                                                        frequency = validTimes.size,
                                                        reminderTimes = validTimes
                                                    )
                                                )
                                            }
                                        }
                                    } else {
                                        application.patientScheduleRepository.update(
                                            scheduleId = updated.id,
                                            draft = com.example.medtrack.model.PatientScheduleDraft(
                                                medicineName = updated.medicineName,
                                                dose = updated.dosage,
                                                dosageForm = updated.dosageForm.ifBlank { "Tablet" },
                                                days = updated.selectedDays.map { it + 1 }.toSet(),
                                                frequency = validTimes.size,
                                                reminderTimes = validTimes
                                            )
                                        )
                                    }

                                    intakePrefs.edit().apply {
                                        putString("form_id_${updated.id}", updated.dosageForm)
                                        putString("intake_id_${updated.id}", updated.intakeTiming)
                                        putString("times_id_${updated.id}", validTimes.joinToString(","))
                                        if (updated.selectedDays.isNotEmpty()) {
                                            putString("days_id_${updated.id}", updated.selectedDays.joinToString(","))
                                        }
                                        if (currentPatientId.isNotBlank()) {
                                            putString("form_${currentPatientId}_${updated.medicineName}", updated.dosageForm)
                                            putString("intake_${currentPatientId}_${updated.medicineName}", updated.intakeTiming)
                                            putString("times_${currentPatientId}_${updated.medicineName}", validTimes.joinToString(","))
                                            if (updated.selectedDays.isNotEmpty()) {
                                                putString("days_${currentPatientId}_${updated.medicineName}", updated.selectedDays.joinToString(","))
                                            }
                                        }
                                    }.apply()

                                    backendMedications = backendMedications.map { existing ->
                                        if (existing.id == updated.id) {
                                            updated.copy(reminderTimes = validTimes)
                                        } else {
                                            existing
                                        }
                                    }

                                    editingSchedule = null
                                    Toast.makeText(context, "Schedule updated", Toast.LENGTH_SHORT).show()
                                } catch (exception: CancellationException) {
                                    throw exception
                                } catch (exception: Exception) {
                                    Toast.makeText(
                                        context,
                                        exception.message ?: "Failed to update schedule.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } finally {
                                    isSavingScheduleEdit = false
                                }
                            }
                        }
                    )
                } else {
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
                        claimBoundInfo = detailState.claimBoundInfo,
                        onRetryClaimCode = detailModel::loadClaimCode,
                        // ambil kode baru
                        onShareCodeClick = detailModel::loadClaimCode,
                        onBackClick = { navController.popBackStack() },
                        onEditProfileClick = {
                            navController.navigate(NavRoute.EditPatientProfile.createRoute(currentPatientId))
                        },
                        onAddScheduleClick = {
                            navController.navigate(NavRoute.AddSchedule.createRoute(currentPatientId))
                        },
                        onScheduleClick = { item ->
                            editingSchedule = item
                        },
                        onDeleteSchedules = { ids ->
                            if (ids.isEmpty()) return@PatientDetailsScreen
                            val itemsToDelete = patientMedications.filter { it.id in ids }
                            detailScope.launch {
                                var deletedCount = 0
                                var lastError: String? = null
                                for (id in ids) {
                                    try {
                                        val targetItem = itemsToDelete.firstOrNull { it.id == id }
                                        if (isOnlineCaregiver) {
                                            BackendApi.deleteMedication(id)
                                            // Hapus juga salinan lokal bila ada agar tidak muncul ulang
                                            val matchingLocal = localSchedules.firstOrNull { local ->
                                                local.id == id || (
                                                    targetItem != null &&
                                                        local.medicineName.equals(
                                                            targetItem.medicineName,
                                                            ignoreCase = true
                                                        ) && local.dose == targetItem.dosage
                                                    )
                                            }
                                            if (matchingLocal != null) {
                                                runCatching {
                                                    application.patientScheduleRepository.delete(matchingLocal.id)
                                                }
                                            }
                                        } else {
                                            application.patientScheduleRepository.delete(id)
                                        }
                                        intakePrefs.edit()
                                            .remove("form_id_$id")
                                            .remove("intake_id_$id")
                                            .remove("times_id_$id")
                                            .remove("days_id_$id")
                                            .apply()
                                        deletedCount += 1
                                    } catch (exception: CancellationException) {
                                        throw exception
                                    } catch (exception: Exception) {
                                        lastError = exception.message
                                    }
                                }
                                val message = when {
                                    deletedCount == ids.size && deletedCount == 1 ->
                                        "Schedule removed"
                                    deletedCount == ids.size ->
                                        "$deletedCount schedules removed"
                                    deletedCount > 0 ->
                                        "$deletedCount of ${ids.size} schedules removed"
                                    else ->
                                        lastError ?: "Failed to remove schedule."
                                }
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            composable(NavRoute.Notifications.route) {
                val sharedViewModel: CaregiverSharedViewModel = hiltViewModel()
                val sharedUiState by sharedViewModel.uiState.collectAsStateWithLifecycle()

                NotificationScreen(
                    connectionRequests = sharedUiState.connectionRequests,
                    acceptedIncomingRequests = sharedUiState.acceptedConnectionNotifications,
                    acceptedOutgoingRequests = sharedUiState.acceptedOutgoingNotifications,
                    declinedRequests = sharedUiState.declinedRequests,
                    isLoading = sharedUiState.isLoading,
                    errorMessage = sharedUiState.errorMessage,
                    onAcceptConnectionRequest = sharedViewModel::acceptConnectionRequest,
                    onDeclineConnectionRequest = sharedViewModel::declineConnectionRequest,
                    onRefresh = sharedViewModel::refresh,
                    onOpened = {
                        unseenAcceptedIds.clear()
                        unseenAcceptedCount = 0
                    },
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
                val patientId = entry.arguments?.getString("patientId").orEmpty()
                val model: AddDailyMedicationViewModel = hiltViewModel()
                val state by model.state.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()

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
                        val validTimes = schedule.reminderTimes
                            .filter { it != "Set time" && it.isNotBlank() }

                        if (patientId.isNotBlank()) {
                            context.getSharedPreferences("schedule_intake_timing", android.content.Context.MODE_PRIVATE)
                                .edit()
                                .apply {
                                    if (schedule.dosageForm.isNotBlank()) {
                                        putString("form_${patientId}_${schedule.medicineName}", schedule.dosageForm)
                                    }
                                    if (schedule.intakeTiming.isNotBlank()) {
                                        putString("intake_${patientId}_${schedule.medicineName}", schedule.intakeTiming)
                                    }
                                    if (validTimes.isNotEmpty()) {
                                        putString("times_${patientId}_${schedule.medicineName}", validTimes.joinToString(","))
                                    }
                                    if (schedule.selectedDays.isNotEmpty()) {
                                        putString("days_${patientId}_${schedule.medicineName}", schedule.selectedDays.joinToString(","))
                                    }
                                }
                                .apply()
                        }

                        scope.launch {
                            // Simpan ke repository jadwal lokal agar alarm & notifikasi langsung terjadwal.
                            runCatching {
                                if (patientId.isNotBlank() && validTimes.isNotEmpty()) {
                                    application.patientScheduleRepository.create(
                                        patientId = patientId,
                                        draft = com.example.medtrack.model.PatientScheduleDraft(
                                            medicineName = schedule.medicineName,
                                            dose = schedule.dosage,
                                            dosageForm = schedule.dosageForm,
                                            days = schedule.selectedDays.map { it + 1 }.toSet(),
                                            frequency = validTimes.size,
                                            reminderTimes = validTimes
                                        )
                                    )
                                }
                            }

                            if (!BackendApi.useDummy && !BackendApi.token.isNullOrBlank()) {
                                model.save(
                                    schedule.medicineName,
                                    schedule.dosage,
                                    validTimes
                                )
                            } else {
                                Toast.makeText(context, "Schedule saved", Toast.LENGTH_SHORT).show()
                                navController.popBackStack()
                            }
                        }
                    }
                )
            }


            // RUTE EDIT PATIENT PROFILE (BARU)
            composable(
                route = NavRoute.EditPatientProfile.route,
                arguments = listOf(navArgument("patientId") { type = NavType.StringType })
            ) {
                val editModel: EditPatientProfileViewModel = hiltViewModel()
                val editState by editModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(editState.isSaved) {
                    if (editState.isSaved) {
                        navController.popBackStack()
                    }
                }

                if (editState.isLoading) {
                    CircularProgressIndicator()
                } else {
                    editState.initialData?.let { data ->
                        EditPatientProfileScreen(
                            initialData = data,
                            isSaving = editState.isSaving,
                            errorMessage = editState.errorMessage,
                            onBackClick = { navController.popBackStack() },
                            onSave = editModel::save
                        )
                    }
                }
            }

            composable(NavRoute.CaregiverShared.route) {
                val sharedViewModel: CaregiverSharedViewModel = hiltViewModel()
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
                    onPatientClick = { patientId ->
                        navController.navigate(NavRoute.PatientDetail.createRoute(patientId))
                    },
                    hasNotificationBadge = incomingConnectionCount > 0 || unseenAcceptedCount > 0,
                    onNotificationClick = {
                        navController.navigate(NavRoute.Notifications.route) { launchSingleTop = true }
                    }
                )
            }

            composable(NavRoute.CaregiverHome.route) {
                DashboardLeaveHandler()

                DashboardRoute(
                    role = user.role,
                    onItemSelected = onCaregiverTab
                )
            }

            composable(NavRoute.CaregiverProfile.route) {
                val model: SessionViewModel = hiltViewModel()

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

                DashboardRoute(
                    role = user.role,
                    onItemSelected = onPatientTab
                )
            }


            composable(NavRoute.PatientProfile.route) {
                val model: SessionViewModel = hiltViewModel()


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
    // Caregiver: izin notifikasi biasa.
    // Pasien ditangani di MainActivity lewat AlarmPermissionModal.
    if (user != null && user.role != UserRole.PATIENT && !notificationsAllowed) {
        NotificationPermissionModal(
            onAllowClick = {
                openAppNotificationSettings(context)
            }
        )
    }
}

private data class BackendMedicationRow(
    val id: String,
    val name: String,
    val dosage: String,
    val time: String?
)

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