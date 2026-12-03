package com.example.medtrack.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.medtrack.MainActivity
import com.example.medtrack.MedTrackApplication
import com.example.medtrack.R
import com.example.medtrack.model.AuthSession
import com.example.medtrack.model.UserRole
import com.example.medtrack.ui.theme.MedTrackBackground
import com.example.medtrack.ui.theme.MedTrackPrimary
import com.example.medtrack.ui.theme.MedTrackSecondary
import com.example.medtrack.ui.theme.MedTrackTertiary
import com.example.medtrack.ui.theme.MedTrackTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class PatientAlarmActivity : ComponentActivity() {

    private val app: MedTrackApplication
        get() = application as MedTrackApplication

    private var allowLeave: Boolean = false
    private var isStillRinging: Boolean = true
    private var latestLabel by mutableStateOf("")
    private var latestIds: ArrayList<String> = arrayListOf()
    private var alarmSignature: String? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Blokir semua tombol Back & gesture Back di level Activity
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Tidak bisa dismiss lewat Back
                }
            }
        )

        enableFullScreenOverLockscreen()
        enableEdgeToEdge()
        hideSystemBars()
        captureIntent(intent)

        setContent {
            val scope = rememberCoroutineScope()
            val ringingRows by remember {
                app.authRepository.sessionState.flatMapLatest { session ->
                    val user = (session as? AuthSession.SignedIn)?.user
                    if (user?.role == UserRole.PATIENT) {
                        app.database.integrationDao().observeRinging(user.id)
                    } else {
                        flowOf(emptyList())
                    }
                }
            }.collectAsStateWithLifecycle(initialValue = null)

            var activeIds by remember { mutableStateOf(latestIds.toList()) }
            var isSnoozing by remember { mutableStateOf(false) }

            LaunchedEffect(ringingRows) {
                val rows = ringingRows ?: return@LaunchedEffect
                if (rows.isEmpty()) {
                    isStillRinging = false
                    allowLeave = true
                    finish()
                    return@LaunchedEffect
                }
                isStillRinging = true
                activeIds = rows.map { it.id }
                latestIds = ArrayList(activeIds)
                val scheduleIds = rows.map { it.scheduleId }.distinct()
                val resolved = withContext(Dispatchers.IO) {
                    val dao = app.database.integrationDao()
                    scheduleIds.mapNotNull { scheduleId ->
                        dao.schedule(scheduleId)?.let { schedule ->
                            val name = schedule.medicineName.trim()
                            val dose = schedule.dose.trim()
                            when {
                                name.isNotEmpty() && dose.isNotEmpty() -> "$name $dose"
                                name.isNotEmpty() -> name
                                else -> null
                            }
                        }
                    }.joinToString(", ")
                }
                if (resolved.isNotBlank()) {
                    latestLabel = resolved
                }
            }

            BackHandler(enabled = true) { }

            MedTrackTheme {
                FullScreenAlarmContent(
                    medicineTitle = latestLabel.ifBlank { "Medication Reminder" },
                    isSnoozing = isSnoozing,
                    onSnoozeClick = {
                        if (isSnoozing) return@FullScreenAlarmContent
                        isSnoozing = true
                        allowLeave = true
                        isStillRinging = false
                        scope.launch {
                            runCatching {
                                app.patientAlarmCoordinator.snooze(activeIds.toSet())
                            }
                            finish()
                        }
                    },
                    onOpenMedTrackClick = {
                        allowLeave = true
                        PatientAlarmService.openedMedTrackForSignature =
                            alarmSignature ?: PatientAlarmService.currentSignature
                        startActivity(
                            Intent(this@PatientAlarmActivity, MainActivity::class.java).addFlags(
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                            )
                        )
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        hideSystemBars()
    }

    override fun onPause() {
        isForeground = false
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        relaunchIfLocked()
    }

    override fun onStop() {
        super.onStop()
        relaunchIfLocked()
    }

    private fun captureIntent(source: Intent?) {
        val label = source?.getStringExtra(EXTRA_MEDICINE_LABEL).orEmpty()
        if (label.isNotBlank()) {
            latestLabel = label
        }
        val ids = source?.getStringArrayListExtra(PatientAlarmScheduler.EXTRA_IDS)
            ?.filter { it.isNotBlank() }
        if (!ids.isNullOrEmpty()) {
            latestIds = ArrayList(ids)
        }
        val sig = source?.getStringExtra(EXTRA_SIGNATURE)
        if (!sig.isNullOrBlank()) {
            alarmSignature = sig
        }
    }

    private fun relaunchIfLocked() {
        val openedSig = PatientAlarmService.openedMedTrackForSignature
        val alreadyOpenedMedTrack = openedSig != null && (
            openedSig == alarmSignature || openedSig == PatientAlarmService.currentSignature
            )
        if (alreadyOpenedMedTrack) {
            allowLeave = true
            if (!isFinishing) finish()
            return
        }
        if (!allowLeave && isStillRinging && !isFinishing) {
            try {
                startActivity(
                    Intent(this, PatientAlarmActivity::class.java)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_NO_USER_ACTION
                        )
                        .putExtra(EXTRA_MEDICINE_LABEL, latestLabel)
                        .putExtra(EXTRA_SIGNATURE, alarmSignature)
                        .putStringArrayListExtra(PatientAlarmScheduler.EXTRA_IDS, latestIds)
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    @Suppress("DEPRECATION")
    private fun enableFullScreenOverLockscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        const val EXTRA_MEDICINE_LABEL = "medicine_label"
        const val EXTRA_SIGNATURE = "alarm_signature"

        @Volatile
        var isForeground: Boolean = false
    }
}

@Composable
private fun FullScreenAlarmContent(
    medicineTitle: String,
    isSnoozing: Boolean,
    onSnoozeClick: () -> Unit,
    onOpenMedTrackClick: () -> Unit
) {
    var currentTime by remember { mutableStateOf(formatCurrentTime()) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = formatCurrentTime()
            delay(1_000L)
        }
    }

    val cardBorderColor = Color(0xFFBBDCDC)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MedTrackBackground)
            .systemBarsPadding()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 20.dp)
        ) {
            Surface(
                color = MedTrackSecondary,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, cardBorderColor)
            ) {
                Text(
                    text = "Medication Alarm",
                    color = MedTrackTertiary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = currentTime,
                color = MedTrackTertiary,
                fontSize = 56.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            border = BorderStroke(1.5.dp, cardBorderColor),
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .background(MedTrackSecondary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.pill),
                        contentDescription = "Medicine",
                        modifier = Modifier.size(44.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = medicineTitle,
                    color = MedTrackTertiary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 32.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Time to take your medicine.",
                    color = MedTrackPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onOpenMedTrackClick,
                enabled = !isSnoozing,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MedTrackPrimary,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = "Open MedTrack",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Button(
                onClick = onSnoozeClick,
                enabled = !isSnoozing,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MedTrackSecondary,
                    contentColor = MedTrackTertiary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = if (isSnoozing) "Snoozing..." else "Snooze 5 mins",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun formatCurrentTime(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
