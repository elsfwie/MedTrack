package com.example.medtrack.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.R
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionStatus

private val primaryColor = Color(0xFF568189)
private val tertiaryColor = Color(0xFF0C3740)
private val searchBackground = Color(0xFFE2F5F5)

@Composable
fun ConnectionAvatar(name: String) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
    ) {
        // model.sharing.CaregiverConnection tidak punya avatarUrl,
        // jadi selalu pakai fallback profile.png
        Image(
            painter = painterResource(id = R.drawable.profile),
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

// connected
@Composable
fun ConnectedCaregiverCard(
    connection: CaregiverConnection,
    onDisconnectClick: () -> Unit,
    onCardClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCardClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ConnectionAvatar(connection.name)

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = connection.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = tertiaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = connection.email,
                fontSize = 12.sp,
                color = primaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Tombol Disconnect
        Button(
            onClick = onDisconnectClick,
            colors = ButtonDefaults.buttonColors(containerColor = searchBackground),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp)
        ) {
            Text("Disconnect", fontSize = 13.sp, color = tertiaryColor, fontWeight = FontWeight.SemiBold)
        }
    }
}

enum class ConnectionNotificationState {
    PENDING,
    ACCEPTED_INCOMING,
    ACCEPTED_OUTGOING,
    DECLINED
}

// card invitation (accept/decline/accepted/declined)
@Composable
fun ConnectionRequestCard(
    connection: CaregiverConnection,
    onAcceptClick: () -> Unit,
    onDeclineClick: () -> Unit,
    notificationState: ConnectionNotificationState = ConnectionNotificationState.PENDING
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConnectionAvatar(connection.name)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = connection.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tertiaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (notificationState) {
                        ConnectionNotificationState.PENDING -> "wants to connect with you"
                        ConnectionNotificationState.ACCEPTED_INCOMING -> "connected with you"
                        ConnectionNotificationState.ACCEPTED_OUTGOING -> "accepted your connection request"
                        ConnectionNotificationState.DECLINED -> "connection request declined"
                    },
                    fontSize = 12.sp,
                    color = primaryColor
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (notificationState != ConnectionNotificationState.PENDING) {
            val statusLabel = if (notificationState == ConnectionNotificationState.DECLINED) {
                "Declined"
            } else {
                "Accepted"
            }
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth().height(38.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = searchBackground,
                    disabledContainerColor = searchBackground,
                    disabledContentColor = tertiaryColor
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(statusLabel, color = tertiaryColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            // Tombol Accept / Decline
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAcceptClick,
                    modifier = Modifier.weight(1f).height(38.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Accept", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onDeclineClick,
                    modifier = Modifier.weight(1f).height(38.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = searchBackground),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Decline", color = tertiaryColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun SuggestedCaregiverCard(
    result: CaregiverSearchResult,
    onConnectClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ConnectionAvatar(result.name)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = tertiaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = result.email,
                fontSize = 12.sp,
                color = primaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))

        val isPending = result.status == ConnectionStatus.REQUEST_SENT
        val isConnected = result.status == ConnectionStatus.CONNECTED
        Button(
            onClick = onConnectClick,
            enabled = !isPending && !isConnected,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isPending || isConnected) searchBackground else primaryColor
            ),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp)
        ) {
            Text(
                text = when {
                    isPending -> "Pending"
                    isConnected -> "Connected"
                    else -> "Connect"
                },
                fontSize = 13.sp,
                color = if (isPending || isConnected) tertiaryColor else Color.White,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}