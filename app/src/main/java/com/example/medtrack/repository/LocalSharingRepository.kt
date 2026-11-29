package com.example.medtrack.repository

import androidx.room.withTransaction
import com.example.medtrack.model.AuthUser
import com.example.medtrack.model.UserProfile
import com.example.medtrack.model.UserRole
import com.example.medtrack.model.sharing.AccessiblePatient
import com.example.medtrack.model.sharing.CaregiverConnection
import com.example.medtrack.model.sharing.CaregiverSearchResult
import com.example.medtrack.model.sharing.ConnectionLists
import com.example.medtrack.model.sharing.ConnectionStatus
import com.example.medtrack.repository.local.ConnectionEntity
import com.example.medtrack.repository.local.MedTrackDatabase
import com.example.medtrack.repository.local.PatientShareEntity
import java.util.UUID
import kotlinx.coroutines.flow.StateFlow

class LocalSharingRepository(
    private val db: MedTrackDatabase,
    private val users: StateFlow<AuthUser?>
) : SharingRepository {

    private val dao = db.integrationDao()

    private fun caregiver(): AuthUser {
        val user = checkNotNull(users.value) {
            "Silakan login."
        }

        check(
            user.role == UserRole.CAREGIVER &&
                    user.id.isNotBlank()
        ) {
            "Fitur ini hanya untuk caregiver."
        }

        return user
    }

    private fun sameSession(user: AuthUser) {
        check(users.value == user) {
            "Sesi berubah. Ulangi tindakan."
        }
    }

    private fun pair(
        first: String,
        second: String
    ): String =
        listOf(first, second)
            .sorted()
            .joinToString("|")

    private suspend fun <T> scoped(
        block: suspend (AuthUser) -> T
    ): T {
        val user = caregiver()

        return db.withTransaction {
            db.medTrackDao().insertProfile(
                UserProfile(
                    id = user.id,
                    name = user.name ?: user.email.orEmpty(),
                    email = user.email.orEmpty(),
                    role = user.role.name
                )
            )

            sameSession(user)
            val result = block(user)
            sameSession(user)

            result
        }
    }

    override suspend fun searchCaregivers(
        query: String
    ): List<CaregiverSearchResult> =
        scoped { me ->
            if (query.isBlank()) {
                emptyList()
            } else {
                dao.searchCaregivers(
                    me.id,
                    query.trim()
                ).map { profile ->
                    val connection =
                        dao.connectionForPair(
                            pair(me.id, profile.id)
                        )

                    val status = when {
                        connection == null ->
                            ConnectionStatus.NONE

                        connection.status == "ACCEPTED" ->
                            ConnectionStatus.CONNECTED

                        connection.fromId == me.id ->
                            ConnectionStatus.REQUEST_SENT

                        else ->
                            ConnectionStatus.REQUEST_RECEIVED
                    }

                    CaregiverSearchResult(
                        id = profile.id,
                        name = profile.name,
                        email = profile.email,
                        status = status
                    )
                }
            }
        }

    override suspend fun getConnections(): ConnectionLists =
        scoped { me ->
            val received =
                mutableListOf<CaregiverConnection>()

            val sent =
                mutableListOf<CaregiverConnection>()

            val connected =
                mutableListOf<CaregiverConnection>()

            dao.connections(me.id).forEach { connection ->
                val otherId =
                    if (connection.fromId == me.id) {
                        connection.toId
                    } else {
                        connection.fromId
                    }

                val profile =
                    dao.profile(otherId) ?: return@forEach

                val item = CaregiverConnection(
                    connectionId = connection.id,
                    caregiverId = profile.id,
                    name = profile.name,
                    email = profile.email
                )

                when {
                    connection.status == "ACCEPTED" ->
                        connected += item

                    connection.toId == me.id ->
                        received += item

                    else ->
                        sent += item
                }
            }

            ConnectionLists(
                received = received,
                sent = sent,
                connected = connected
            )
        }

    override suspend fun getAccessiblePatients():
            List<AccessiblePatient> =
        scoped { me ->
            dao.accessiblePatients(me.id).map { patient ->
                val sharedBy =
                    if (patient.createdBy == me.id) {
                        null
                    } else {
                        dao.profile(patient.createdBy)?.name
                            ?: "Caregiver"
                    }

                AccessiblePatient(
                    id = patient.id,
                    name = patient.name,
                    age = patient.age,
                    emergencyContact = patient.emergencyContact,
                    sharedBy = sharedBy
                )
            }
        }

    override suspend fun sendConnectionRequest(
        caregiverId: String
    ) {
        scoped { me ->
            require(
                caregiverId.isNotBlank() &&
                        caregiverId != me.id
            ) {
                "Pilih caregiver lain."
            }

            check(
                dao.profile(caregiverId)?.role ==
                        UserRole.CAREGIVER.name
            ) {
                "Caregiver tidak ditemukan."
            }

            val key = pair(me.id, caregiverId)
            val existing = dao.connectionForPair(key)

            if (existing != null) {
                check(
                    existing.status == "ACCEPTED" ||
                            existing.fromId == me.id
                ) {
                    "Ada permintaan masuk. Terima atau tolak terlebih dahulu."
                }
            } else {
                dao.insertConnection(
                    ConnectionEntity(
                        id = UUID.randomUUID().toString(),
                        pairKey = key,
                        fromId = me.id,
                        toId = caregiverId,
                        status = "PENDING"
                    )
                )
            }
        }
    }

    override suspend fun acceptConnectionRequest(
        connectionId: String
    ) {
        scoped { me ->
            check(
                dao.accept(connectionId, me.id) == 1
            ) {
                "Permintaan tidak tersedia atau Anda bukan penerimanya."
            }
        }
    }

    override suspend fun declineConnectionRequest(
        connectionId: String
    ) {
        scoped { me ->
            check(
                dao.decline(connectionId, me.id) == 1
            ) {
                "Permintaan tidak tersedia atau Anda bukan penerimanya."
            }
        }
    }

    override suspend fun disconnectConnection(
        connectionId: String
    ) {
        scoped { me ->
            require(connectionId.isNotBlank()) {
                "ID koneksi tidak boleh kosong."
            }

            check(
                dao.disconnect(
                    id = connectionId,
                    me = me.id
                ) == 1
            ) {
                "Koneksi tidak tersedia atau Anda bukan bagian dari koneksi tersebut."
            }
        }
    }

    override suspend fun sharePatient(
        patientId: String,
        caregiverId: String
    ) {
        scoped { me ->
            val patient =
                checkNotNull(dao.patient(patientId)) {
                    "Pasien tidak ditemukan."
                }

            check(patient.createdBy == me.id) {
                "Hanya pemilik pasien yang dapat membagikan."
            }

            require(caregiverId != me.id) {
                "Pasien tidak perlu dibagikan kepada diri sendiri."
            }

            val connection = checkNotNull(
                dao.connectionForPair(
                    pair(me.id, caregiverId)
                )
            ) {
                "Hubungkan caregiver terlebih dahulu."
            }

            check(connection.status == "ACCEPTED") {
                "Koneksi belum disetujui."
            }

            dao.insertShare(
                PatientShareEntity(
                    patientId = patientId,
                    caregiverId = caregiverId,
                    connectionId = connection.id
                )
            )
        }
    }
}