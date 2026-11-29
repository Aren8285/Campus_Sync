package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.ModerationReport
import com.campussync.app.data.model.ReportStatus
import com.campussync.app.domain.repository.ModerationCursor
import com.campussync.app.domain.repository.ModerationPage
import com.campussync.app.domain.repository.ModerationRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreModerationRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : ModerationRepository {

    private val reports = firestore.collection(REPORTS)
    private val users = firestore.collection(USERS)

    override suspend fun getReports(cursor: ModerationCursor?): ModerationPage {
        val uid = requireUid()

        try {
            val profile = users.document(uid).get().awaitResult()
            val collegeId = profile.getString("collegeId").orEmpty()
            if (collegeId.isBlank() || !isSecurityOrAdmin(profile)) {
                throw AppException("Only security or admins can review reports.")
            }

            var query: Query = reports
                .whereEqualTo("collegeId", collegeId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(ModerationRepository.PAGE_SIZE.toLong())

            cursor?.let {
                query = query.startAfter(Timestamp(java.util.Date(it.createdAt)))
            }

            val page = query.get().awaitResult().documents.map { it.toModerationReport() }
            val next = if (page.size == ModerationRepository.PAGE_SIZE) {
                page.lastOrNull()?.createdAt?.let { ModerationCursor(it) }
            } else {
                null
            }
            return ModerationPage(page, next)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't load reports.")
        }
    }

    override suspend fun updateReport(
        reportId: String,
        status: ReportStatus,
        resolutionNote: String
    ) {
        val uid = requireUid()
        if (reportId.isBlank()) throw AppException("This report could not be found.")
        if (status == ReportStatus.Open) {
            throw AppException("Choose reviewed or dismissed.")
        }

        try {
            reports.document(reportId)
                .update(
                    mapOf(
                        "status" to status.wireValue,
                        "resolutionNote" to resolutionNote.trim().take(MAX_NOTE),
                        "reviewedBy" to uid,
                        "reviewedAt" to FieldValue.serverTimestamp()
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't update this report.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private fun isSecurityOrAdmin(profile: com.google.firebase.firestore.DocumentSnapshot): Boolean {
        val role = profile.getString("role").orEmpty()
        val badges = (profile.get("badges") as? List<*>)?.filterIsInstance<String>().orEmpty()
        return role == ROLE_ADMIN || badges.contains(BADGE_SECURITY)
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toModerationReport():
        ModerationReport = ModerationReport(
        id = id,
        reporterId = getString("reporterId").orEmpty(),
        reportedUserId = getString("reportedUserId").orEmpty(),
        collegeId = getString("collegeId").orEmpty(),
        targetType = getString("targetType").orEmpty(),
        targetId = getString("targetId").orEmpty(),
        reason = getString("reason").orEmpty(),
        details = getString("details").orEmpty(),
        status = ReportStatus.fromWire(getString("status")),
        resolutionNote = getString("resolutionNote").orEmpty(),
        createdAt = getTimestamp("createdAt")?.toDate()?.time
    )

    private companion object {
        const val REPORTS = "reports"
        const val USERS = "users"
        const val ROLE_ADMIN = "admin"
        const val BADGE_SECURITY = "security"
        const val MAX_NOTE = 200
    }
}
