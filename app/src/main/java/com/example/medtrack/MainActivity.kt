package com.example.medtrack

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.medtrack.alarm.PatientAlarmNotification
import com.example.medtrack.alarm.PatientAlarmWork
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import com.example.medtrack.navigation.MedTrackNavigation
import com.example.medtrack.reminder.platform.ReminderIntents
import com.example.medtrack.reminder.platform.ReminderOpenRequest
import com.example.medtrack.ui.components.StatusDot
import com.example.medtrack.ui.theme.MedTrackTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val app: MedTrackApplication
        get() = application as MedTrackApplication

    private var notificationAllowed by
    mutableStateOf(false)

    private var exactAllowed by
    mutableStateOf(false)

    private var overlayAllowed by
    mutableStateOf(false)

    var pendingReminderOpen by
    mutableStateOf<ReminderOpenRequest?>(null)
        private set

    fun consumeReminderOpenRequest() {
        pendingReminderOpen = null
    }

    private fun captureReminderOpenRequest(intent: Intent?) {
        val request = ReminderIntents.readOpenRequest(intent)
        if (request != null) {
            pendingReminderOpen = request
        }
    }

    private val requestNotification =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) {
            refresh()
            PatientAlarmWork.enqueue(this)
        }

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(savedInstanceState)

        captureReminderOpenRequest(intent)
        enableEdgeToEdge()
        refresh()

        setContent {
            val session by app.authRepository.sessionState
                .collectAsStateWithLifecycle()

            val user =
                (session as? AuthSession.SignedIn)?.user

            MedTrackTheme {
                Column(
                    Modifier.fillMaxSize()
                ) {
                    if (
                        user?.role == UserRole.PATIENT &&
                        (!notificationAllowed || !exactAllowed || !overlayAllowed)
                    ) {
                        Column(
                            Modifier.statusBarsPadding()
                        ) {
                            if (!notificationAllowed) {
                                TextButton(
                                    onClick = {
                                        if (
                                            Build.VERSION.SDK_INT >= 33
                                        ) {
                                            requestNotification.launch(
                                                Manifest.permission.POST_NOTIFICATIONS
                                            )
                                        } else {
                                            notificationSettings()
                                        }
                                    }
                                ) {
                                    Text(
                                        "Izinkan notifikasi alarm"
                                    )
                                }

                                TextButton(
                                    onClick = ::notificationSettings
                                ) {
                                    Text(
                                        "Pengaturan notifikasi"
                                    )
                                }
                            }

                            if (!exactAllowed) {
                                TextButton(
                                    onClick = {
                                        if (
                                            Build.VERSION.SDK_INT >= 31
                                        ) {
                                            openSettings(
                                                Intent(
                                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                    Uri.parse(
                                                        "package:$packageName"
                                                    )
                                                )
                                            )
                                        }
                                    }
                                ) {
                                    Text(
                                        "Izinkan alarm dan pengingat"
                                    )
                                }
                            }

                            if (!overlayAllowed) {
                                TextButton(
                                    onClick = {
                                        openSettings(
                                            Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:$packageName")
                                            )
                                        )
                                    }
                                ) {
                                    Text(
                                        "Izinkan alarm fullscreen di atas aplikasi"
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        Modifier.weight(1f)
                    ) {
                        MedTrackNavigation(
                            pendingReminderOpen = pendingReminderOpen,
                            onConsumeReminderOpen = ::consumeReminderOpenRequest
                        )

                        // Indikator backend, melayang di kanan atas di semua layar.
                        StatusDot(
                            modifier = Modifier.align(Alignment.TopEnd)
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        refresh()
        PatientAlarmWork.enqueue(this)
    }

    override fun onNewIntent(
        intent: Intent
    ) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureReminderOpenRequest(intent)
    }

    private fun refresh() {
        notificationAllowed =
            PatientAlarmNotification.allowed(this)

        exactAllowed =
            app.patientAlarmScheduler.allowed()

        overlayAllowed =
            Settings.canDrawOverlays(this)
    }

    private fun notificationSettings() {
        openSettings(
            Intent(
                Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            )
                .putExtra(
                    Settings.EXTRA_APP_PACKAGE,
                    packageName
                )
                .putExtra(
                    Settings.EXTRA_CHANNEL_ID,
                    PatientAlarmNotification.CHANNEL
                )
        )
    }

    private fun openSettings(
        settingsIntent: Intent
    ) {
        try {
            startActivity(settingsIntent)
        } catch (_: ActivityNotFoundException) {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }
}