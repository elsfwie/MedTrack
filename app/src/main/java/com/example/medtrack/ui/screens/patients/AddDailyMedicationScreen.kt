package com.example.medtrack.ui.screens.patients

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.medtrack.repository.ManagedMedicationRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AddDailyMedicationState(
    val saving: Boolean = false,
    val saved: Boolean = false,
    val error: String? = null
)

class AddDailyMedicationViewModel(
    private val patientId: String,
    private val repository: ManagedMedicationRepository
) : ViewModel() {

    private val mutableState = MutableStateFlow(AddDailyMedicationState())
    val state = mutableState.asStateFlow()

    fun save(name: String, dose: String, time: String) {
        if (mutableState.value.saving || mutableState.value.saved) return

        mutableState.value = AddDailyMedicationState(saving = true)

        viewModelScope.launch {
            try {
                repository.create(
                    patientId = patientId,
                    name = name,
                    dose = dose,
                    time = time
                )
                mutableState.value = AddDailyMedicationState(saved = true)
            } catch (exception: CancellationException) {
                mutableState.value = AddDailyMedicationState()
                throw exception
            } catch (exception: Exception) {
                val message = when (exception) {
                    is IOException ->
                        "Koneksi terputus. Periksa daftar jadwal sebelum mencoba lagi."

                    is IllegalArgumentException,
                    is IllegalStateException -> exception.message

                    else -> null
                }

                mutableState.value = AddDailyMedicationState(
                    error = message ?: "Jadwal gagal disimpan."
                )
            }
        }
    }
}

@Composable
fun AddDailyMedicationScreen(
    state: AddDailyMedicationState,
    onSave: (String, String, String) -> Unit,
    onBack: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var dose by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf("") }

    val editable = !state.saving && !state.saved

    BackHandler(enabled = state.saving) {}

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack, enabled = editable) {
            Text("Kembali")
        }

        Text(
            text = "Tambah jadwal harian",
            style = MaterialTheme.typography.headlineSmall
        )

        Text("Pengingat berulang setiap hari pada jam yang dipilih.")

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Nama obat") },
            modifier = Modifier.fillMaxWidth(),
            enabled = editable,
            singleLine = true
        )

        OutlinedTextField(
            value = dose,
            onValueChange = { dose = it },
            label = { Text("Dosis") },
            modifier = Modifier.fillMaxWidth(),
            enabled = editable,
            singleLine = true
        )

        OutlinedTextField(
            value = time,
            onValueChange = { time = it },
            label = { Text("Jam (HH:mm)") },
            supportingText = { Text("Contoh: 08:30") },
            modifier = Modifier.fillMaxWidth(),
            enabled = editable,
            singleLine = true
        )

        state.error?.let { message ->
            Text(text = message, color = MaterialTheme.colorScheme.error)
        }

        Button(
            onClick = { onSave(name, dose, time) },
            enabled = editable &&
                    name.isNotBlank() &&
                    dose.isNotBlank() &&
                    time.isNotBlank()
        ) {
            Text(if (state.saving) "Menyimpan…" else "Simpan jadwal")
        }
    }
}