package com.example.medtrack.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.medtrack.R
import com.example.medtrack.ui.screens.patients.ConnectedCaregiver

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePatientModal(
    caregivers: List<ConnectedCaregiver>,
    onDismiss: () -> Unit,
    onSend: (List<String>) -> Unit
) {
    val primaryColor = Color(0xFF568189)
    val tertiaryColor = Color(0xFF0C3740)
    val searchBackground = Color(0xFFE2F5F5)
    val searchBorder = Color(0xFFB9DCDD)

    var searchQuery by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    val filtered = caregivers.filter {
        it.name.contains(searchQuery, ignoreCase = true)
    }

    val isAllSelected = filtered.isNotEmpty() && filtered.all { it.id in selectedIds }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 48.dp, height = 5.dp)
                    .background(tertiaryColor.copy(alpha = 0.3f), RoundedCornerShape(50))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            // Search
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        "Search",
                        color = primaryColor,
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Image(
                        painter = painterResource(id = R.drawable.search),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = searchBackground,
                    unfocusedContainerColor = searchBackground,
                    focusedBorderColor = searchBorder,
                    unfocusedBorderColor = searchBorder
                ),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 14.sp,
                    color = tertiaryColor
                ),
                singleLine = true
            )

            // Radio Button Select All + Jumlah Selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clickable {
                        selectedIds = if (isAllSelected) {
                            // batalin yg muncul aja
                            selectedIds - filtered.map { it.id }.toSet()
                        } else {
                            // select all
                            selectedIds + filtered.map { it.id }.toSet()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .border(
                            width = 1.5.dp,
                            color = if (isAllSelected) tertiaryColor else tertiaryColor,
                            shape = CircleShape
                        )
                        .background(
                            if (isAllSelected) tertiaryColor else Color.Transparent,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isAllSelected) {
                        Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = if (selectedIds.isEmpty()) "No caregiver selected"
                    else "${selectedIds.size} selected",
                    fontSize = 13.sp,
                    color = tertiaryColor,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.weight(1f))

                Text(
                    text = if (isAllSelected) "Clear" else "Select all",
                    fontSize = 13.sp,
                    color = primaryColor,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Grid profil caregiver
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(filtered) { caregiver ->
                    val isSelected = caregiver.id in selectedIds

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            selectedIds = if (isSelected) {
                                selectedIds - caregiver.id
                            } else {
                                selectedIds + caregiver.id
                            }
                        }
                    ) {
                        // Foto bulat
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) tertiaryColor else Color.Transparent,
                                    shape = CircleShape
                                )
                                .padding(if (isSelected) 6.dp else 0.dp)
                        ) {
                            if (caregiver.avatarUrl != null) {
                                AsyncImage(
                                    model = caregiver.avatarUrl,
                                    contentDescription = caregiver.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.profile),
                                    contentDescription = caregiver.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // ambil nama depan
                        val displayName = caregiver.name.trim().split(" ").firstOrNull() ?: caregiver.name

                        val nameFontSize = when {
                            displayName.length > 14 -> 10.sp
                            displayName.length > 10 -> 11.sp
                            displayName.length > 7 -> 12.sp
                            else -> 13.sp
                        }

                        Text(
                            text = displayName,
                            fontSize = nameFontSize,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = tertiaryColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            minLines = 1,
                            lineHeight = 14.sp,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Cancel + Send
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = searchBackground),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel", color = tertiaryColor, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { onSend(selectedIds.toList()) },
                    enabled = selectedIds.isNotEmpty(),
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Send", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}