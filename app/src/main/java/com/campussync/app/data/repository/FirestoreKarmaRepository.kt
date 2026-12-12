package com.campussync.app.data.repository

import com.campussync.app.core.karma.KarmaFlair
import com.campussync.app.core.karma.KarmaReason
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.KarmaEntry
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.KarmaRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreKarmaRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : KarmaRepository {

    private val ledger = firestore.collection(LEDGER)
    private val users = firestore.collection(USERS)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getMyEntries(limit: Int): List<KarmaEntry> {
        val uid = requireUid()

        try {
            return ledger
                .whereEqualTo("userId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { snapshot ->
                    if (!snapshot.exists()) return@mapNotNull null
                    KarmaEntry(
                        id = snapshot.id,
                        userId = snapshot.getString("userId").orEmpty(),
                        collegeId = snapshot.getString("collegeId").orEmpty(),
                        delta = snapshot.getLong("delta") ?: 0L,
                        reason = KarmaReason.fromWire(snapshot.getString("reason")),
                        refType = snapshot.getString("refType").orEmpty(),
                        refId = snapshot.getString("refId").orEmpty(),
                        actorId = snapshot.getString("actorId").orEmpty(),
                        createdAt = snapshot.getTimestamp("createdAt")?.toDate()?.time
                    )
                }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your karma history.")
        }
    }

    override suspend fun getLeaderboard(limit: Int): List<UserProfile> {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            return users
                .whereEqualTo("collegeId", collegeId)
                .orderBy("karma", Query.Direction.DESCENDING)
                .limit(limit.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toUserProfile() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the leaderboard.")
        }
    }

    override suspend fun setFlair(flair: KarmaFlair?) {
        val uid = requireUid()

        try {
            users.document(uid).update("flair", flair?.wireValue ?: "")
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't save your flair.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private suspend fun collegeIdOf(uid: String): String {
        cachedCollege?.let { (cachedUid, collegeId) ->
            if (cachedUid == uid) return collegeId
        }

        val snapshot = try {
            users.document(uid).get().awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your college.")
        }

        val collegeId = snapshot.getString("collegeId").orEmpty()
        if (collegeId.isBlank()) {
            throw AppException("Finish your profile first.")
        }

        cachedCollege = uid to collegeId
        return collegeId
    }

    private companion object {
        const val LEDGER = "karmaLedger"
        const val USERS = "users"
    }
}
