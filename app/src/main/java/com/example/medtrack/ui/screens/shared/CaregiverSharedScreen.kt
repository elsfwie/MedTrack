package com.example.medtrack.ui.screens.shared

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.R
import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.ui.components.CaregiverBottomNavigationBar
import com.example.medtrack.ui.components.ConnectedCaregiverCard
import com.example.medtrack.ui.components.ConnectionAvatar
import com.example.medtrack.ui.components.DisconnectConfirmDialog
import com.example.medtrack.ui.components.Header
import com.example.medtrack.ui.components.OfflinePopup
import com.example.medtrack.ui.components.SuggestedCaregiverCard
import com.example.medtrack.ui.screens.patients.PatientGridCard
import com.example.medtrack.ui.screens.patients.toPatientListItem
import com.example.medtrack.ui.theme.MedTrackTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaregiverSharedScreen(
    uiState: SharingUiState,
    onSearchQueryChanged: (String) -> Unit,
    onTabSelected: (SharingTab) -> Unit,
    onRefresh: () -> Unit,
    onSendConnectionRequest: (String) -> Unit,
    onAcceptConnectionRequest: (String) -> Unit,
    onDeclineConnectionRequest: (String) -> Unit,
    onSharePatient: (String, String) -> Unit,
    onItemSelected: (Int) -> Unit,
    onPatientClick: (String) -> Unit = {},
    onNotificationClick: () -> Unit = {},
    onDisconnect: (String) -> Unit,
    hasNotificationBadge: Boolean = false,
    previewMode: Boolean = false
) {
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var pendingDisconnectConnection by remember { mutableStateOf<CaregiverConnection?>(null) }
    val context = LocalContext.current

    LaunchedEffect(previewMode) {
        if (!previewMode) {
            onRefresh()
        }
    }

    pendingDisconnectConnection?.let { target ->
        DisconnectConfirmDialog(
            caregiverName = target.name,
            isDisconnecting = uiState.isActionRunning,
            onCancel = { pendingDisconnectConnection = null },
            onConfirm = {
                onDisconnect(target.caregiverId)
                pendingDisconnectConnection = null
            }
        )
    }

    // Popup offline: backend tidak jalan -> coba lagi (reload) atau pakai data dummy.
    val backendOffline by BackendApi.offline.collectAsState()
    if (backendOffline) {
        OfflinePopup(
            onRetry = {
                BackendApi.offline.value = false
                onRefresh()
            },
            onUseDummy = {
                BackendApi.useDummy = true
                BackendApi.offline.value = false
                onRefresh()
            }
        )
    }

    val primaryColor = Color(0xFF568189)
    val secondaryColor = Color(0xFFD5F3F3)
    val tertiaryColor = Color(0xFF0C3740)
    val searchBackground = Color(0xFFE2F5F5)
    val searchBorder = Color(0xFFB9DCDD)
    val focusManager = LocalFocusManager.current

    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        onSearchQueryChanged("")
        focusManager.clearFocus()
    }

    Scaffold(
        topBar = {
            AnimatedVisibility(
                visible = !isSearchActive,
                enter = fadeIn(),
                exit = fadeOut()
            ) { Header(title = "Sharing") }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !isSearchActive,
                enter = fadeIn(),
                exit = fadeOut()
            ) {

                CaregiverBottomNavigationBar(
                    selectedIndex = 2,
                    onItemSelected = onItemSelected
                )
            }
        },
        containerColor = Color.White
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp)
                .animateContentSize()
        ) {
            Spacer(modifier = Modifier.height(if (isSearchActive) 16.dp else 22.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedVisibility(
                    visible = isSearchActive,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    IconButton(
                        onClick = {
                            isSearchActive = false
                            onSearchQueryChanged("")
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.arrow),
                            contentDescription = "Back",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                val interactionSource = remember { MutableInteractionSource() }
                val isFocused by interactionSource.collectIsFocusedAsState()

                LaunchedEffect(isFocused, uiState.searchQuery, previewMode) {
                    if (previewMode) return@LaunchedEffect
                    if (isFocused) {
                        if (!isSearchActive) isSearchActive = true
                    } else {
                        if (uiState.searchQuery.isEmpty() && isSearchActive) isSearchActive = false
                    }
                }

                // search bar
                BasicTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    interactionSource = interactionSource,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = tertiaryColor,
                        fontSize = 12.sp
                    ),
                    cursorBrush = SolidColor(tertiaryColor),
                    decorationBox = { innerTextField ->
                        OutlinedTextFieldDefaults.DecorationBox(
                            value = uiState.searchQuery,
                            innerTextField = innerTextField,
                            enabled = true,
                            singleLine = true,
                            visualTransformation = VisualTransformation.None,
                            interactionSource = interactionSource,
                            placeholder = {
                                Text(
                                    text = "Search",
                                    fontSize = 14.sp,
                                    color = primaryColor
                                )
                            },
                            leadingIcon = {
                                Image(
                                    painter = painterResource(id = R.drawable.search),
                                    contentDescription = "Search",
                                    modifier = Modifier.size(24.dp)
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            container = {
                                OutlinedTextFieldDefaults.Container(
                                    enabled = true,
                                    isError = false,
                                    interactionSource = interactionSource,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = searchBackground,
                                        unfocusedContainerColor = searchBackground,
                                        focusedBorderColor = searchBorder,
                                        unfocusedBorderColor = searchBorder
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                        )
                    }
                )

                AnimatedVisibility(
                    visible = !isSearchActive,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    // notification
                    IconButton(
                        onClick = onNotificationClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = R.drawable.bell),
                                contentDescription = "Notifications",
                                modifier = Modifier.size(26.dp),
                                contentScale = ContentScale.Fit
                            )
                            if (uiState.connectionRequests.isNotEmpty() || hasNotificationBadge) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .align(Alignment.TopEnd)
                                        .background(Color(0xFFE53935), CircleShape)
                                )
                            }
                        }
                    }
                }
            }

            // Tab Caregiver / Patients
            AnimatedVisibility(
                visible = !isSearchActive,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(20.dp))
                    SharingTabRow(
                        selectedTab = uiState.selectedTab,
                        onTabSelected = onTabSelected,
                        activeColor = tertiaryColor,
                        inactiveColor = primaryColor,
                        indicatorColor = tertiaryColor,
                        dividerColor = searchBorder
                    )
                }
            }

            uiState.errorMessage?.let { message ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val sharedPatients = uiState.patients.filter {
                    !it.sharedBy.isNullOrBlank() && it.sharedBy != "null"
                }

                when {
                    isSearchActive && uiState.isSearching -> {
                        CircularProgressIndicator(color = primaryColor)
                    }

                    isSearchActive && uiState.searchQuery.isNotBlank() && uiState.searchResults.isNotEmpty() -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            items(
                                items = uiState.searchResults,
                                key = { it.id }
                            ) { result ->
                                SuggestedCaregiverCard(
                                    result = result,
                                    onConnectClick = {
                                        onSendConnectionRequest(result.id)
                                        Toast.makeText(
                                            context,
                                            "Connection request sent to ${result.name}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                                HorizontalDivider(color = searchBorder.copy(alpha = 0.5f))
                            }
                        }
                    }

                    !isSearchActive && uiState.selectedTab == SharingTab.CAREGIVER &&
                        uiState.isLoading && uiState.isCaregiverTabEmpty -> {
                        CircularProgressIndicator(color = primaryColor)
                    }

                    !isSearchActive && uiState.selectedTab == SharingTab.CAREGIVER &&
                        !uiState.isCaregiverTabEmpty -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            if (uiState.connectionRequests.isNotEmpty() || hasNotificationBadge) {
                                item(key = "banner_requests") {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 12.dp)
                                            .clickable { onNotificationClick() },
                                        shape = RoundedCornerShape(12.dp),
                                        color = searchBackground,
                                        border = BorderStroke(1.dp, searchBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Image(
                                                painter = painterResource(id = R.drawable.bell),
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "${uiState.connectionRequests.size} new connection request(s) · Tap to review in Notifications",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = tertiaryColor
                                            )
                                        }
                                    }
                                }
                            }

                            if (uiState.connectedCaregivers.isNotEmpty()) {
                                item(key = "header_connected") {
                                    SharingSectionHeader(
                                        title = "Connected Caregivers (${uiState.connectedCaregivers.size})",
                                        color = tertiaryColor
                                    )
                                }
                                items(
                                    items = uiState.connectedCaregivers,
                                    key = { "conn_${it.connectionId}" }
                                ) { connection ->
                                    ConnectedCaregiverCard(
                                        connection = connection,
                                        onDisconnectClick = {
                                            pendingDisconnectConnection = connection
                                        }
                                    )
                                    HorizontalDivider(color = searchBorder.copy(alpha = 0.5f))
                                }
                            } else if (uiState.pendingSentRequests.isEmpty()) {
                                item(key = "no_connected_hint") {
                                    Text(
                                        text = "No connected caregivers yet.",
                                        fontSize = 14.sp,
                                        color = primaryColor,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }

                            if (uiState.pendingSentRequests.isNotEmpty()) {
                                item(key = "header_sent") {
                                    SharingSectionHeader(
                                        title = "Pending Requests (${uiState.pendingSentRequests.size})",
                                        color = tertiaryColor
                                    )
                                }
                                items(
                                    items = uiState.pendingSentRequests,
                                    key = { "sent_${it.connectionId}" }
                                ) { sent ->
                                    PendingSentConnectionCard(
                                        connection = sent,
                                        primaryColor = primaryColor,
                                        tertiaryColor = tertiaryColor,
                                        badgeColor = searchBackground
                                    )
                                    HorizontalDivider(color = searchBorder.copy(alpha = 0.5f))
                                }
                            }
                        }
                    }

                    !isSearchActive && uiState.selectedTab == SharingTab.PATIENT &&
                        uiState.isLoading && sharedPatients.isEmpty() -> {
                        CircularProgressIndicator(color = primaryColor)
                    }

                    !isSearchActive && uiState.selectedTab == SharingTab.PATIENT &&
                        sharedPatients.isNotEmpty() -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            gridItems(
                                items = sharedPatients,
                                key = { "shared_patient_${it.id}" }
                            ) { patient ->
                                PatientGridCard(
                                    patient = patient.toPatientListItem(),
                                    isSelected = false,
                                    isSelectionMode = false,
                                    sharedBy = patient.sharedBy,
                                    onClick = { onPatientClick(patient.id) },
                                    onLongClick = {}
                                )
                            }
                        }
                    }

                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AnimatedContent(
                                targetState = isSearchActive,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "SharingEmptyStateAnimation"
                            ) { activeSearch ->
                                val (title, description) = when {
                                    activeSearch && uiState.searchQuery.isNotBlank() ->
                                        "No Results Found" to "No accounts match your search."
                                    activeSearch ->
                                        "Search Accounts" to "Type a name to find connections or caregivers."
                                    uiState.selectedTab == SharingTab.CAREGIVER ->
                                        "Empty List" to "You have no connection at this moment."
                                    else ->
                                        "Empty List" to "You have no shared patient at this moment."
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = title,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = tertiaryColor,
                                        textAlign = TextAlign.Center
                                    )
                                    if (description.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = description,
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = primaryColor,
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
        }
    }
}

@Composable
private fun SharingSectionHeader(
    title: String,
    color: Color
) {
    Text(
        text = title,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
private fun PendingSentConnectionCard(
    connection: CaregiverConnection,
    primaryColor: Color,
    tertiaryColor: Color,
    badgeColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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

        Surface(
            color = badgeColor,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.25f))
        ) {
            Text(
                text = "Pending",
                fontSize = 12.sp,
                color = tertiaryColor,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SharedPatientCard(
    patient: AccessiblePatient,
    primaryColor: Color,
    tertiaryColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ConnectionAvatar(patient.name)

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = patient.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = tertiaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${patient.age} yrs · Shared by ${patient.sharedBy.orEmpty()}",
                fontSize = 12.sp,
                color = primaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SharingTabRow(
    selectedTab: SharingTab,
    onTabSelected: (SharingTab) -> Unit,
    activeColor: Color,
    inactiveColor: Color,
    indicatorColor: Color,
    dividerColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        SharingTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onTabSelected(tab) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = tab.label,
                    fontSize = 16.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) activeColor else inactiveColor,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (selected) 3.dp else 1.dp)
                        .background(if (selected) indicatorColor else dividerColor)
                )
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun PreviewCaregiverShared() {
    MedTrackTheme {
        CaregiverSharedScreen(
            uiState = SharingUiState(),
            onSearchQueryChanged = {},
            onTabSelected = {},
            onRefresh = {},
            onSendConnectionRequest = {},
            onAcceptConnectionRequest = {},
            onDeclineConnectionRequest = {},
            onSharePatient = { _, _ -> },
            onItemSelected = {},
            onNotificationClick = {},
            onDisconnect = {},
            previewMode = false
        )
    }
}