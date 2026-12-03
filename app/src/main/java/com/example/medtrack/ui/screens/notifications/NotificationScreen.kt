package com.example.medtrack.ui.screens.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.ui.components.ConnectionNotificationState
import com.example.medtrack.ui.components.ConnectionRequestCard
import com.example.medtrack.ui.components.Header
import com.example.medtrack.ui.theme.MedTrackBackground
import com.example.medtrack.ui.theme.MedTrackPrimary
import com.example.medtrack.ui.theme.MedTrackTertiary
import com.example.medtrack.ui.theme.MedTrackTheme

@Composable
fun NotificationScreen(
    connectionRequests: List<CaregiverConnection> = emptyList(),
    acceptedIncomingRequests: List<CaregiverConnection> = emptyList(),
    acceptedOutgoingRequests: List<CaregiverConnection> = emptyList(),
    declinedRequests: List<CaregiverConnection> = emptyList(),
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onAcceptConnectionRequest: (String) -> Unit = {},
    onDeclineConnectionRequest: (String) -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpened: () -> Unit = {},
    onBackClick: () -> Unit = {}
) {
    LaunchedEffect(Unit) {
        onOpened()
        onRefresh()
    }

    val totalNotifications =
        connectionRequests.size +
            acceptedIncomingRequests.size +
            acceptedOutgoingRequests.size +
            declinedRequests.size
    val hasAnyNotification = totalNotifications > 0

    Scaffold(
        topBar = {
            Header(
                title = "Notifications",
                onBackClick = onBackClick
            )
        },
        containerColor = MedTrackBackground
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp)
        ) {
            errorMessage?.let { message ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading && !hasAnyNotification -> {
                        CircularProgressIndicator(color = MedTrackPrimary)
                    }

                    hasAnyNotification -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 16.dp)
                        ) {
                            item(key = "header_requests") {
                                Text(
                                    text = "Notifications ($totalNotifications)",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MedTrackTertiary,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }

                            items(
                                items = connectionRequests,
                                key = { "pending_${it.connectionId}" }
                            ) { request ->
                                ConnectionRequestCard(
                                    connection = request,
                                    notificationState = ConnectionNotificationState.PENDING,
                                    onAcceptClick = {
                                        onAcceptConnectionRequest(request.connectionId)
                                    },
                                    onDeclineClick = {
                                        onDeclineConnectionRequest(request.connectionId)
                                    }
                                )
                                HorizontalDivider(
                                    color = Color(0xFFB9DCDD).copy(alpha = 0.5f)
                                )
                            }

                            items(
                                items = acceptedOutgoingRequests,
                                key = { "accepted_out_${it.connectionId}" }
                            ) { accepted ->
                                ConnectionRequestCard(
                                    connection = accepted,
                                    notificationState = ConnectionNotificationState.ACCEPTED_OUTGOING,
                                    onAcceptClick = {},
                                    onDeclineClick = {}
                                )
                                HorizontalDivider(
                                    color = Color(0xFFB9DCDD).copy(alpha = 0.5f)
                                )
                            }

                            items(
                                items = acceptedIncomingRequests,
                                key = { "accepted_in_${it.connectionId}" }
                            ) { accepted ->
                                ConnectionRequestCard(
                                    connection = accepted,
                                    notificationState = ConnectionNotificationState.ACCEPTED_INCOMING,
                                    onAcceptClick = {},
                                    onDeclineClick = {}
                                )
                                HorizontalDivider(
                                    color = Color(0xFFB9DCDD).copy(alpha = 0.5f)
                                )
                            }

                            items(
                                items = declinedRequests,
                                key = { "declined_${it.connectionId}" }
                            ) { declined ->
                                ConnectionRequestCard(
                                    connection = declined,
                                    notificationState = ConnectionNotificationState.DECLINED,
                                    onAcceptClick = {},
                                    onDeclineClick = {}
                                )
                                HorizontalDivider(
                                    color = Color(0xFFB9DCDD).copy(alpha = 0.5f)
                                )
                            }
                        }
                    }

                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Empty List",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = MedTrackTertiary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "No notifications yet. All your\nupdates will appear here.",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = MedTrackPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun PreviewNotificationScreen() {
    MedTrackTheme {
        NotificationScreen(
            connectionRequests = listOf(
                CaregiverConnection(
                    connectionId = "c1",
                    caregiverId = "cg1",
                    name = "Dr. Sarah Jenkins",
                    email = "sarah@example.com"
                )
            ),
            acceptedOutgoingRequests = listOf(
                CaregiverConnection(
                    connectionId = "c2",
                    caregiverId = "cg2",
                    name = "Nurse Bob Smith",
                    email = "bob@example.com",
                    isIncoming = false
                )
            ),
            declinedRequests = listOf(
                CaregiverConnection(
                    connectionId = "c3",
                    caregiverId = "cg3",
                    name = "Rina Pratama",
                    email = "rina@example.com",
                    isIncoming = true
                )
            )
        )
    }
}
