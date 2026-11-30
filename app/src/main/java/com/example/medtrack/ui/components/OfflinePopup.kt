package com.example.medtrack.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

// Popup sederhana saat backend tidak bisa dihubungi.
// "Try again" mengulang aksi terakhir, "Use Dummy" lanjut dengan data dummy.
@Composable
fun OfflinePopup(
    onRetry: () -> Unit,
    onUseDummy: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onRetry,
        title = { Text("Backend is not Online") },
        text = { Text("Try again or continue using dummy data.") },
        confirmButton = {
            TextButton(onClick = onRetry) {
                Text("Try again")
            }
        },
        dismissButton = {
            TextButton(onClick = onUseDummy) {
                Text("Use Dummy")
            }
        }
    )
}
