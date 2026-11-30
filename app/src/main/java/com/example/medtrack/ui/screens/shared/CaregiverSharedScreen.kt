package com.example.medtrack.ui.screens.shared

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.R
import com.example.medtrack.repository.BackendApi
import com.example.medtrack.ui.components.CaregiverBottomNavigationBar
import com.example.medtrack.ui.components.Header
import com.example.medtrack.ui.components.OfflinePopup
import com.example.medtrack.ui.theme.MedTrackTheme
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api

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
    onNotificationClick: () -> Unit = {},
    onDisconnect: (String) -> Unit,
    previewMode: Boolean = false
) {
    var selectedTab by rememberSaveable { mutableStateOf(SharingTab.CAREGIVER) }
    var isSearchActive by rememberSaveable { mutableStateOf(false) }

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
                        Image(
                            painter = painterResource(id = R.drawable.bell),
                            contentDescription = "Notifications",
                            modifier = Modifier.size(26.dp),
                            contentScale = ContentScale.Fit
                        )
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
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
                            selectedTab == SharingTab.CAREGIVER ->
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