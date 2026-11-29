package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusAlert
import com.campussync.app.data.model.CampusAlertSeverity
import com.campussync.app.domain.repository.CampusAlertCursor
import com.campussync.app.domain.repository.CampusAlertPage
import com.campussync.app.domain.repository.CampusAlertRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreCampusAlertRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : CampusAlertRepository {

    private val alerts = firestore.collection(CAMPUS_ALERTS)
    private val users = firestore.collection(USERS)

    override suspend fun getAlerts(cursor: CampusAlertCursor?): CampusAlertPage {
        val collegeId = requireCollegeId()

        try {
            var query: Query = alerts
                .whereEqualTo("collegeId", collegeId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(CampusAlertRepository.PAGE_SIZE.toLong())

            cursor?.let {
                query = query.startAfter(Timestamp(java.util.Date(it.createdAt)))
            }

            val page = query.get().awaitResult().documents.map { it.toCampusAlert() }
            val next = if (page.size == CampusAlertRepository.PAGE_SIZE) {
                page.lastOrNull()?.createdAt?.let { CampusAlertCursor(it) }
            } else {
                null
            }
            return CampusAlertPage(page, next)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't load campus alerts.")
        }
    }

    override suspend fun getUrgent(limit: Long): List<CampusAlert> {
        val collegeId = requireCollegeId()

        try {
            return alerts
                .whereEqualTo("collegeId", collegeId)
                .whereEqualTo("severity", CampusAlertSeverity.Urgent.wireValue)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit)
                .get()
                .awaitResult()
                .documents
                .map { it.toCampusAlert() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            // Home's banner is a bonus: a failed read or a missing college just
            // hides it instead of failing the feed.
            return emptyList()
        }
    }

    override suspend fun create(
        title: String,
        body: String,
        severity: CampusAlertSeverity,
        expiresAt: Long?
    ) {
        val uid = requireUid()

        try {
            val profile = users.document(uid).get().awaitResult()
            val collegeId = profile.getString("collegeId").orEmpty()
            val badges = (profile.get("badges") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")
            if (!isSecurityOrAdmin(profile)) {
                throw AppException("Only security or admins can post campus alerts.")
            }

            val data = mutableMapOf<String, Any?>(
                "collegeId" to collegeId,
                "title" to title.trim(),
                "body" to body.trim(),
                "severity" to severity.wireValue,
                "authorId" to uid,
                "authorName" to profile.getString("name").orEmpty(),
                "authorBadge" to if (badges.contains(BADGE_SECURITY)) BADGE_SECURITY else ROLE_ADMIN,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (expiresAt != null) data["expiresAt"] = Timestamp(java.util.Date(expiresAt))

            alerts.add(data).awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't post the campus alert.")
        }
    }

    override suspend fun delete(alertId: String) {
        if (alertId.isBlank()) throw AppException("This alert could not be found.")

        try {
            alerts.document(alertId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't delete this campus alert.")
        }
    }

    private suspend fun requireCollegeId(): String {
        val uid = requireUid()
        val collegeId = try {
            users.document(uid).get().awaitResult().getString("collegeId").orEmpty()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your college.")
        }
        if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")
        return collegeId
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private fun isSecurityOrAdmin(profile: com.google.firebase.firestore.DocumentSnapshot): Boolean {
        val role = profile.getString("role").orEmpty()
        val badges = (profile.get("badges") as? List<*>)?.filterIsInstance<String>().orEmpty()
        return role == ROLE_ADMIN || badges.contains(BADGE_SECURITY)
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toCampusAlert(): CampusAlert =
        CampusAlert(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            title = getString("title").orEmpty(),
            body = getString("body").orEmpty(),
            severity = CampusAlertSeverity.fromWire(getString("severity")),
            authorId = getString("authorId").orEmpty(),
            authorName = getString("authorName").orEmpty(),
            authorBadge = getString("authorBadge").orEmpty(),
            createdAt = getTimestamp("createdAt")?.toDate()?.time,
            expiresAt = getTimestamp("expiresAt")?.toDate()?.time
        )

    private companion object {
        const val CAMPUS_ALERTS = "campusAlerts"
        const val USERS = "users"
        const val ROLE_ADMIN = "admin"
        const val BADGE_SECURITY = "security"
    }
}
