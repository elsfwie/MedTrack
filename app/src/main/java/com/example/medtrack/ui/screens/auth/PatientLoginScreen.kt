package com.example.medtrack.ui.screens.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medtrack.R
import com.example.medtrack.ui.components.BackButton
import com.example.medtrack.ui.theme.MedTrackTheme

@Composable
fun PatientLoginScreen(
    uiState: PatientLoginUiState,
    onCodeChanged: (String) -> Unit,
    onAgeChanged: (String) -> Unit,
    onEnterClick: () -> Unit,
    onDialogDismissed: () -> Unit,
    onLoginClick: () -> Unit,
    onBackClick: () -> Unit
) {
    val code = uiState.code
    val errorMessage = uiState.codeError ?: uiState.loginError
    val canInteract = !uiState.isLoading && !uiState.isLoggedIn
    if (uiState.showAgeDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isLoading) {
                    onDialogDismissed()
                }
            },
            title = {
                Text("Verifikasi umur pasien")
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = uiState.age,
                        onValueChange = onAgeChanged,
                        label = {
                            Text("Umur")
                        },
                        enabled = !uiState.isLoading,
                        singleLine = true,
                        isError = uiState.ageError != null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number
                        )
                    )

                    uiState.ageError?.let { message ->
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    uiState.loginError?.let { message ->
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isLoading,
                    onClick = onLoginClick
                ) {
                    Text(
                        if (uiState.isLoading) {
                            "Memverifikasi..."
                        } else {
                            "Verifikasi"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isLoading,
                    onClick = onDialogDismissed
                ) {
                    Text("Batal")
                }
            }
        )
    }

    val placeholderColor = Color(0xFF95AAAA)
    val inputBackgroundColor = MaterialTheme.colorScheme.secondary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .padding(horizontal = 32.dp)
    ) {
        BackButton(
            onBackClick = onBackClick,
            modifier = Modifier.padding(top = 20.dp)
        )

        Spacer(modifier = Modifier.height(100.dp))

        Text(
            text = "Enter the Code\nfrom your Caregiver",
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(42.dp))
        BasicTextField(
            value = code,
            onValueChange = { newValue ->
                // Membatasi input ke maksimal enam angka 0–9.
                if (
                    newValue.length <= 6 &&
                    newValue.all {
                        it in '0'..'9' || it.uppercaseChar() in 'A'..'F'
                    }
                ) {
                    onCodeChanged(newValue)
                }
            },
            enabled = canInteract,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 20.sp,
                color = Color.Black
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (canInteract) {
                        onEnterClick()
                    }
                }
            ),
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            color = inputBackgroundColor,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.key),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (code.isEmpty()) {
                            Text(
                                text = "Enter your code",
                                style = MaterialTheme.typography.bodyMedium,
                                color = placeholderColor
                            )
                        }

                        innerTextField()
                    }
                }
            }
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 5.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(
                    color = if (canInteract) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    },
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(enabled = canInteract) {
                    onEnterClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (uiState.isLoading) {
                    "Verifying..."
                } else {
                    "Enter"
                },
                color = Color.White,
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun EnterCodePreview() {
    MedTrackTheme {
        PatientLoginScreen(
            uiState = PatientLoginUiState(),
            onCodeChanged = {},
            onAgeChanged = {},
            onEnterClick = {},
            onDialogDismissed = {},
            onLoginClick = {},
            onBackClick = {}
        )
    }
}