package com.example.medtrack.repository

import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionLists
import com.example.medtrack.model.sharing.ConnectionStatus

class FakeSharingRepository : SharingRepository {

    private val demoCaregivers = listOf(
        CaregiverSearchResult(
            id = "cg_1",
            name = "Dr. Sarah Jenkins",
            email = "sarah.jenkins@example.com",
            status = ConnectionStatus.NONE
        ),
        CaregiverSearchResult(
            id = "cg_2",
            name = "Nurse Bob Smith",
            email = "bob.smith@example.com",
            status = ConnectionStatus.CONNECTED
        )
    )

    private val connections = ConnectionLists(
        connected = listOf(
            CaregiverConnection(
                connectionId = "conn_1",
                caregiverId = "cg_2",
                name = "Nurse Bob Smith",
                email = "bob.smith@example.com"
            )
        )
    )

    override suspend fun searchCaregivers(
        query: String
    ): List<CaregiverSearchResult> {
        if (query.isBlank()) return emptyList()
        return demoCaregivers.filter {
            it.name.contains(query, ignoreCase = true) ||
                    it.email.contains(query, ignoreCase = true)
        }
    }

    override suspend fun getConnections(): ConnectionLists {
        return connections
    }

    override suspend fun getAccessiblePatients(): List<AccessiblePatient> {
        return emptyList()
    }

    override suspend fun sendConnectionRequest(caregiverId: String) {}

    override suspend fun acceptConnectionRequest(connectionId: String) {}

    override suspend fun declineConnectionRequest(connectionId: String) {}

    override suspend fun sharePatient(
        patientId: String,
        caregiverId: String
    ) {}
}
