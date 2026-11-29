package com.example.medtrack.repository

import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionLists
import com.example.medtrack.model.sharing.ConnectionStatus

class FakeSharingRepository : SharingRepository {

    private val demoCaregivers = mutableListOf(
        CaregiverSearchResult("cg_1", "Dr. Sarah Jenkins", "sarah.jenkins@example.com", ConnectionStatus.NONE),
        CaregiverSearchResult("cg_2", "Nurse Bob Smith", "bob.smith@example.com", ConnectionStatus.CONNECTED),
        CaregiverSearchResult("cg_3", "Rina Pratama", "rina.pratama@gmail.com", ConnectionStatus.REQUEST_RECEIVED),
        CaregiverSearchResult("cg_4", "Andi Nugroho", "andi.nugroho@gmail.com", ConnectionStatus.REQUEST_SENT)
    )

    private val connected = mutableListOf(
        CaregiverConnection("conn_1", "cg_2", "Nurse Bob Smith", "bob.smith@example.com")
    )
    private val received = mutableListOf(
        CaregiverConnection("conn_3", "cg_3", "Rina Pratama", "rina.pratama@gmail.com")
    )
    private val sent = mutableListOf(
        CaregiverConnection("conn_4", "cg_4", "Andi Nugroho", "andi.nugroho@gmail.com")
    )

    private val patients = listOf(
        AccessiblePatient("p1", "Anna", 79, "0812-3451-6382", "Nurse Bob Smith"),
        AccessiblePatient("p2", "Bambang", 72, "0812-1111-2222", "Nurse Bob Smith")
    )

    override suspend fun searchCaregivers(query: String): List<CaregiverSearchResult> {
        if (query.isBlank()) return emptyList()
        return demoCaregivers.filter {
            it.name.contains(query, ignoreCase = true) ||
                    it.email.contains(query, ignoreCase = true)
        }
    }

    override suspend fun getConnections(): ConnectionLists {
        return ConnectionLists(
            received = received.toList(),
            sent = sent.toList(),
            connected = connected.toList()
        )
    }

    override suspend fun getAccessiblePatients(): List<AccessiblePatient> {
        return patients
    }

    override suspend fun sendConnectionRequest(caregiverId: String) {
        val target = demoCaregivers.firstOrNull { it.id == caregiverId } ?: return
        if (sent.any { it.caregiverId == caregiverId }) return
        sent.add(CaregiverConnection("conn_$caregiverId", target.id, target.name, target.email))
        demoCaregivers[demoCaregivers.indexOf(target)] = target.copy(status = ConnectionStatus.REQUEST_SENT)
    }

    override suspend fun acceptConnectionRequest(connectionId: String) {
        val target = received.firstOrNull { it.connectionId == connectionId } ?: return
        received.remove(target)
        connected.add(target)
        val index = demoCaregivers.indexOfFirst { it.id == target.caregiverId }
        if (index != -1) demoCaregivers[index] = demoCaregivers[index].copy(status = ConnectionStatus.CONNECTED)
    }

    override suspend fun declineConnectionRequest(connectionId: String) {
        val target = received.firstOrNull { it.connectionId == connectionId } ?: return
        received.remove(target)
        val index = demoCaregivers.indexOfFirst { it.id == target.caregiverId }
        if (index != -1) demoCaregivers[index] = demoCaregivers[index].copy(status = ConnectionStatus.NONE)
    }

    override suspend fun disconnectConnection(connectionId: String) {
        val target = connected.firstOrNull { it.connectionId == connectionId } ?: return
        connected.remove(target)
        val index = demoCaregivers.indexOfFirst { it.id == target.caregiverId }
        if (index != -1) demoCaregivers[index] = demoCaregivers[index].copy(status = ConnectionStatus.NONE)
    }

    override suspend fun sharePatient(patientId: String, caregiverId: String) {
        // dummy: no-op, nanti diganti Supabase
    }
}