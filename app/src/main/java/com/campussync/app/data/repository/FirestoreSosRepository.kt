package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.SosAlert
import com.campussync.app.data.model.SosStatus
import com.campussync.app.domain.repository.SosCursor
import com.campussync.app.domain.repository.SosPage
import com.campussync.app.domain.repository.SosRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

@Singleton
class FirestoreSosRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : SosRepository {

    private val alerts = firestore.collection(SOS_ALERTS)
    private val users = firestore.collection(USERS)

    override suspend fun myAlert(): SosAlert? {
        val uid = requireUid()
        return try {
            val snapshot = alerts.document(uid).get().awaitResult()
            if (snapshot.exists()) snapshot.toSosAlert() else null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't check your SOS alert.")
        }
    }

    override suspend fun send(
        locationNote: String,
        latitude: Double?,
        longitude: Double?
    ): SosAlert {
        val uid = requireUid()

        try {
            val profile = users.document(uid).get().awaitResult()
            val collegeId = profile.getString("collegeId").orEmpty()
            if (collegeId.isBlank()) {
                throw AppException("Your profile isn't set up yet.")
            }

            val data = mutableMapOf<String, Any?>(
                "collegeId" to collegeId,
                "userId" to uid,
                "userName" to profile.getString("name").orEmpty(),
                "username" to profile.getString("username").orEmpty(),
                "phone" to profile.getString("emergencyContactPhone").orEmpty(),
                "locationNote" to locationNote.trim().take(MAX_LOCATION_NOTE),
                "status" to SosStatus.Active.wireValue,
                "acknowledgedBy" to null,
                "acknowledgedByName" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            // Coordinates are optional: without permission the notes carry the location.
            if (latitude != null && longitude != null) {
                data["latitude"] = latitude
                data["longitude"] = longitude
            }

            alerts.document(uid).set(data).awaitCompletion()

            return SosAlert(
                id = uid,
                collegeId = collegeId,
                userId = uid,
                userName = profile.getString("name").orEmpty(),
                username = profile.getString("username").orEmpty(),
                phone = profile.getString("emergencyContactPhone").orEmpty(),
                latitude = latitude,
                longitude = longitude,
                locationNote = locationNote.trim().take(MAX_LOCATION_NOTE),
                status = SosStatus.Active,
                acknowledgedBy = null,
                acknowledgedByName = "",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't send your SOS alert. Please try again.")
        }
    }

    override suspend fun cancel() {
        val uid = requireUid()
        try {
            alerts.document(uid)
                .update(
                    mapOf(
                        "status" to SosStatus.Cancelled.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't cancel your SOS alert.")
        }
    }

    override suspend fun acknowledge(alertId: String) {
        val uid = requireUid()
        if (alertId.isBlank()) throw AppException("This alert could not be found.")

        try {
            val profile = users.document(uid).get().awaitResult()
            alerts.document(alertId)
                .update(
                    mapOf(
                        "status" to SosStatus.Acknowledged.wireValue,
                        "acknowledgedBy" to uid,
                        "acknowledgedByName" to profile.getString("name").orEmpty(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't acknowledge this alert.")
        }
    }

    override suspend fun resolve(alertId: String) {
        if (alertId.isBlank()) throw AppException("This alert could not be found.")

        try {
            alerts.document(alertId)
                .update(
                    mapOf(
                        "status" to SosStatus.Resolved.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't resolve this alert.")
        }
    }

    override fun observeOpenAlerts(): Flow<List<SosAlert>> = flow {
        val uid = requireUid()
        val profile = users.document(uid).get().awaitResult()
        val collegeId = profile.getString("collegeId").orEmpty()
        if (!isSecurityOrAdmin(profile) || collegeId.isBlank()) return@flow

        emitAll(
            callbackFlow {
                val registration = alerts
                    .whereEqualTo("collegeId", collegeId)
                    .whereIn(
                        "status",
                        listOf(SosStatus.Active.wireValue, SosStatus.Acknowledged.wireValue)
                    )
                    .orderBy("updatedAt", Query.Direction.DESCENDING)
                    .limit(SosRepository.OPEN_LIMIT.toLong())
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            close(error.toFirestoreException("We couldn't load SOS alerts."))
                            return@addSnapshotListener
                        }
                        trySend(
                            snapshot?.documents?.map { it.toSosAlert() }.orEmpty()
                        )
                    }
                awaitClose { registration.remove() }
            }
        )
    }

    override suspend fun getHistory(cursor: SosCursor?): SosPage {
        val uid = requireUid()
        return try {
            val profile = users.document(uid).get().awaitResult()
            val collegeId = profile.getString("collegeId").orEmpty()
            if (!isSecurityOrAdmin(profile) || collegeId.isBlank()) {
                return SosPage(emptyList(), null)
            }

            var query: Query = alerts
                .whereEqualTo("collegeId", collegeId)
                .whereIn(
                    "status",
                    listOf(SosStatus.Resolved.wireValue, SosStatus.Cancelled.wireValue)
                )
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(SosRepository.PAGE_SIZE.toLong())

            cursor?.let {
                query = query.startAfter(Timestamp(java.util.Date(it.updatedAt)))
            }

            val documents = query.get().awaitResult().documents
            val page = documents.map { it.toSosAlert() }
            val next = if (page.size == SosRepository.PAGE_SIZE) {
                page.lastOrNull()?.updatedAt?.let { SosCursor(it) }
            } else {
                null
            }
            SosPage(page, next)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the SOS history.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private fun isSecurityOrAdmin(profile: com.google.firebase.firestore.DocumentSnapshot): Boolean {
        val role = profile.getString("role").orEmpty()
        val badges = (profile.get("badges") as? List<*>)?.filterIsInstance<String>().orEmpty()
        return role == ROLE_ADMIN || badges.contains(BADGE_SECURITY)
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toSosAlert(): SosAlert = SosAlert(
        id = id,
        collegeId = getString("collegeId").orEmpty(),
        userId = getString("userId").orEmpty(),
        userName = getString("userName").orEmpty(),
        username = getString("username").orEmpty(),
        phone = getString("phone").orEmpty(),
        latitude = getDouble("latitude"),
        longitude = getDouble("longitude"),
        locationNote = getString("locationNote").orEmpty(),
        status = SosStatus.fromWire(getString("status")),
        acknowledgedBy = getString("acknowledgedBy"),
        acknowledgedByName = getString("acknowledgedByName").orEmpty(),
        createdAt = getTimestamp("createdAt")?.toDate()?.time,
        updatedAt = getTimestamp("updatedAt")?.toDate()?.time
    )

    private companion object {
        const val SOS_ALERTS = "sosAlerts"
        const val USERS = "users"
        const val ROLE_ADMIN = "admin"
        const val BADGE_SECURITY = "security"
        const val MAX_LOCATION_NOTE = 200
    }
}
