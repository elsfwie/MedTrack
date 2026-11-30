package com.example.medtrack.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.medtrack.repository.BackendApi

// Indikator status backend: hijau = online, merah = offline.
// Melayang di kanan atas, tampil di semua layar.
@Composable
fun StatusDot(
    modifier: Modifier = Modifier
) {
    val backendOnline by BackendApi.online.collectAsState()

    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 10.dp, end = 14.dp)
            .size(12.dp)
            .background(
                color = if (backendOnline) Color(0xFF2E7D32) else Color(0xFFC62828),
                shape = CircleShape
            )
    )
}
