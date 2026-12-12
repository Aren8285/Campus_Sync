package com.campussync.app.data.repository

import com.campussync.app.core.util.isCampusImage
import com.campussync.app.data.model.AnswerDraft
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.Doubt
import com.campussync.app.data.model.DoubtAnswer
import com.campussync.app.data.model.DoubtDraft
import com.campussync.app.data.model.DoubtStatus
import com.campussync.app.data.model.UserProfile
import com.campussync.app.core.karma.KarmaReason
import com.campussync.app.domain.repository.DoubtCursor
import com.campussync.app.domain.repository.DoubtFilter
import com.campussync.app.domain.repository.DoubtPage
import com.campussync.app.domain.repository.DoubtRepository
import com.campussync.app.domain.repository.DoubtSort
import com.campussync.app.domain.repository.DoubtStatusFilter
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreDoubtRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val karmaAwarder: KarmaAwarder
) : DoubtRepository {

    private val doubts = firestore.collection(DOUBTS)
    private val users = firestore.collection(USERS)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getDoubts(
        status: DoubtStatusFilter,
        filter: DoubtFilter?,
        sort: DoubtSort,
        cursor: DoubtCursor?,
        pageSize: Int
    ): DoubtPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            var query: Query = doubts.whereEqualTo("collegeId", collegeId)

            status.wireValue?.let { query = query.whereEqualTo("status", it) }

            // Only one extra filter besides the status chips keeps the index list short.
            query = when (filter) {
                is DoubtFilter.Semester -> query.whereEqualTo("semester", filter.value.toLong())
                is DoubtFilter.Subject -> query.whereEqualTo("subject", filter.value)
                null -> query
            }

            query = when (sort) {
                DoubtSort.New -> query.orderBy("createdAt", Query.Direction.DESCENDING)
                DoubtSort.Top -> query
                    .orderBy("score", Query.Direction.DESCENDING)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
            }

            if (cursor != null) {
                query = when (sort) {
                    DoubtSort.New -> query.startAfter(Timestamp(Date(cursor.createdAt)))
                    DoubtSort.Top ->
                        query.startAfter(cursor.score, Timestamp(Date(cursor.createdAt)))
                }
            }

            val page = query.limit(pageSize.toLong()).get().awaitResult()
            val mapped = page.documents.mapNotNull { it.toDoubt() }
            val last = mapped.lastOrNull()
            val nextCursor = if (mapped.size >= pageSize && last != null) {
                DoubtCursor(score = last.score, createdAt = last.createdAt ?: 0L)
            } else {
                null
            }

            return DoubtPage(doubts = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the doubts.")
        }
    }

    override suspend fun getDoubt(doubtId: String): Doubt? {
        requireUid()

        return try {
            doubts.document(doubtId).get().awaitResult().toDoubt()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this doubt.")
        }
    }

    override suspend fun createDoubt(author: UserProfile, draft: DoubtDraft): String {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val clean = validateDoubt(draft)

        val reference = doubts.document()
        val data = mutableMapOf<String, Any>(
            "collegeId" to collegeId,
            "authorId" to uid,
            "authorName" to author.name,
            "title" to clean.title,
            "body" to clean.body,
            "subject" to clean.subject,
            "department" to clean.department,
            "semester" to clean.semester.toLong(),
            "imageUrls" to clean.imageUrls,
            "status" to DoubtStatus.Open.wireValue,
            "answerCount" to 0L,
            "upvotedBy" to emptyList<String>(),
            "score" to 0L,
            "reportCount" to 0L,
            "createdAt" to FieldValue.serverTimestamp()
        )

        try {
            // acceptedAnswerId is written empty: rules reject it on a new doubt.
            reference.set(data).awaitResult()
            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't post this doubt. Please try again.")
        }
    }

    override suspend fun deleteDoubt(doubtId: String) {
        requireUid()

        try {
            doubts.document(doubtId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this doubt.")
        }
    }

    override suspend fun setUpvoted(doubtId: String, upvoted: Boolean) {
        val uid = requireUid()

        try {
            firestore.runTransaction { transaction ->
                val reference = doubts.document(doubtId)
                val snapshot = transaction.get(reference)
                if (!snapshot.exists()) {
                    throw AppException("This doubt is no longer available.")
                }

                val current = (snapshot.get("upvotedBy") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                val next = if (upvoted) {
                    if (uid in current) current else current + uid
                } else {
                    current - uid
                }

                // No karma for a doubt upvote: only answer upvotes pay, so the
                // asker gains nothing here and a removed upvote takes nothing.
                transaction.update(
                    reference,
                    mapOf("upvotedBy" to next, "score" to next.size.toLong())
                )
                Unit
            }.awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save your upvote.")
        }
    }

    override suspend fun getAnswers(doubtId: String): List<DoubtAnswer> {
        requireUid()

        return try {
            doubts.document(doubtId)
                .collection(ANSWERS)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(ANSWER_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toAnswer(doubtId) }
                // The accepted answer first, then the highest scored, then oldest.
                .sortedWith(
                    compareByDescending<DoubtAnswer> { it.accepted }
                        .thenByDescending { it.score }
                        .thenBy { it.createdAt ?: 0L }
                )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the answers.")
        }
    }

    override suspend fun addAnswer(
        doubtId: String,
        author: UserProfile,
        draft: AnswerDraft
    ): String {
        val uid = requireUid()
        collegeIdOf(uid)
        val clean = validateAnswer(draft)

        val doubtReference = doubts.document(doubtId)
        // A new doubt needs the caller's data on the answer and one more answer.
        val answerReference = doubtReference.collection(ANSWERS).document()

        try {
            val batch = firestore.batch()
            batch.set(
                answerReference,
                mapOf(
                    "authorId" to uid,
                    "authorName" to author.name,
                    "body" to clean.body,
                    "imageUrls" to clean.imageUrls,
                    "upvotedBy" to emptyList<String>(),
                    "score" to 0L,
                    "accepted" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                doubtReference,
                "answerCount",
                FieldValue.increment(1)
            )
            batch.commit().awaitCompletion()
            return answerReference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't post this answer. Please try again.")
        }
    }

    override suspend fun deleteAnswer(doubtId: String, answerId: String) {
        requireUid()

        val doubtReference = doubts.document(doubtId)
        val answerReference = doubtReference.collection(ANSWERS).document(answerId)

        try {
            val snapshot = answerReference.get().awaitResult()
            if (!snapshot.exists()) throw AppException("This answer is already gone.")
            // Rules also refuse this, so a solved doubt cannot lose its answer.
            if (snapshot.getBoolean("accepted") == true) {
                throw AppException("The accepted answer cannot be deleted.")
            }

            val batch = firestore.batch()
            batch.delete(answerReference)
            batch.update(doubtReference, "answerCount", FieldValue.increment(-1))
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't delete this answer.")
        }
    }

    override suspend fun setAnswerUpvoted(
        doubtId: String,
        answerId: String,
        upvoted: Boolean
    ) {
        val uid = requireUid()
        val reference = doubts.document(doubtId).collection(ANSWERS).document(answerId)

        try {
            firestore.runTransaction { transaction ->
                val snapshot = transaction.get(reference)
                if (!snapshot.exists()) {
                    throw AppException("This answer is no longer available.")
                }

                val current = (snapshot.get("upvotedBy") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                val next = if (upvoted) {
                    if (uid in current) current else current + uid
                } else {
                    current - uid
                }

                // Only a new upvote pays karma, and only for the answer's author.
                if (upvoted && uid !in current) {
                    val parent = transaction.get(doubts.document(doubtId))
                    karmaAwarder.award(
                        transaction = transaction,
                        receiverId = snapshot.getString("authorId").orEmpty(),
                        collegeId = parent.getString("collegeId").orEmpty(),
                        reason = KarmaReason.DoubtAnswerUpvote,
                        refType = "doubt_answer",
                        refId = answerId
                    )
                }

                transaction.update(
                    reference,
                    mapOf("upvotedBy" to next, "score" to next.size.toLong())
                )
                Unit
            }.awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save your upvote.")
        }
    }

    override suspend fun acceptAnswer(doubtId: String, answerId: String) {
        val uid = requireUid()

        val doubtReference = doubts.document(doubtId)
        val answerReference = doubtReference.collection(ANSWERS).document(answerId)

        try {
            val doubt = doubtReference.get().awaitResult().toDoubt()
                ?: throw AppException("This doubt is no longer available.")
            if (doubt.authorId != uid) {
                throw AppException("Only the student who asked can accept an answer.")
            }

            val answer = answerReference.get().awaitResult()
            if (!answer.exists()) throw AppException("This answer is no longer available.")
            if (answer.getString("authorId") == uid) {
                throw AppException("You can't accept your own answer.")
            }

            val batch = firestore.batch()
            batch.update(
                doubtReference,
                mapOf(
                    "status" to DoubtStatus.Solved.wireValue,
                    "acceptedAnswerId" to answerId
                )
            )
            batch.update(answerReference, "accepted", true)

            // Changing the accepted answer clears the previous one in the same batch.
            val previous = doubt.acceptedAnswerId
            if (previous != null && previous != answerId) {
                batch.update(
                    doubtReference.collection(ANSWERS).document(previous),
                    "accepted",
                    false
                )
            }

            // The accepted answer's author earns karma. The ledger ID contains the
            // answer, so switching back to the same answer never pays twice.
            karmaAwarder.award(
                batch = batch,
                receiverId = answer.getString("authorId").orEmpty(),
                collegeId = doubt.collegeId,
                reason = KarmaReason.AnswerAccepted,
                refType = "doubt_answer",
                refId = answerId
            )

            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't accept this answer.")
        }
    }

    override suspend fun getMyDoubts(): List<Doubt> {
        val uid = requireUid()

        try {
            return doubts
                .whereEqualTo("authorId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toDoubt() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your doubts.")
        }
    }

    override suspend fun getMyAnswers(): List<DoubtAnswer> {
        val uid = requireUid()

        try {
            // One collection-group query instead of a read per doubt.
            return firestore.collectionGroup(ANSWERS)
                .whereEqualTo("authorId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toAnswer(it.reference.parent.parent?.id.orEmpty()) }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your answers.")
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
            throw AppException("Finish your profile before opening Learn.")
        }

        cachedCollege = uid to collegeId
        return collegeId
    }

    private fun validateDoubt(draft: DoubtDraft): DoubtDraft {
        val title = draft.title.trim()
        if (title.isBlank()) throw AppException("Give your doubt a short title.")
        if (title.length > MAX_TITLE) {
            throw AppException("Titles can be up to $MAX_TITLE characters.")
        }

        val body = draft.body.trim()
        if (body.isBlank()) throw AppException("Describe what you need help with.")
        if (body.length > MAX_BODY) {
            throw AppException("Doubt details can be up to $MAX_BODY characters.")
        }

        val subject = draft.subject.trim()
        if (subject.isBlank()) throw AppException("Add the subject.")
        if (subject.length > MAX_SUBJECT) {
            throw AppException("Subjects can be up to $MAX_SUBJECT characters.")
        }

        val department = draft.department.trim()
        if (department.length > MAX_DEPARTMENT) {
            throw AppException("Departments can be up to $MAX_DEPARTMENT characters.")
        }

        if (draft.semester !in SEMESTERS) {
            throw AppException("Pick a semester from 1 to 8.")
        }

        return draft.copy(
            title = title,
            body = body,
            subject = subject,
            department = department,
            imageUrls = cleanImages(draft.imageUrls, MAX_IMAGES)
        )
    }

    private fun validateAnswer(draft: AnswerDraft): AnswerDraft {
        val body = draft.body.trim()
        if (body.isBlank()) throw AppException("Write your answer first.")
        if (body.length > MAX_BODY) {
            throw AppException("Answers can be up to $MAX_BODY characters.")
        }

        return draft.copy(
            body = body,
            imageUrls = cleanImages(draft.imageUrls, MAX_ANSWER_IMAGES)
        )
    }

    private fun cleanImages(urls: List<String>, max: Int): List<String> {
        val links = urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (links.size > max) {
            throw AppException("Use at most $max photos.")
        }
        if (links.any { !isCampusImage(it) }) {
            throw AppException("Choose a photo or enter a valid HTTPS image link.")
        }
        return links
    }

    private fun DocumentSnapshot.toDoubt(): Doubt? {
        if (!exists()) return null

        return Doubt(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            authorId = getString("authorId").orEmpty(),
            authorName = getString("authorName").orEmpty(),
            title = getString("title").orEmpty(),
            body = getString("body").orEmpty(),
            subject = getString("subject").orEmpty(),
            department = getString("department").orEmpty(),
            semester = (getLong("semester") ?: 1L).toInt(),
            imageUrls = (get("imageUrls") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            status = DoubtStatus.fromWire(getString("status")),
            acceptedAnswerId = getString("acceptedAnswerId"),
            answerCount = getLong("answerCount") ?: 0L,
            upvotedBy = (get("upvotedBy") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            score = getLong("score") ?: 0L,
            reportCount = getLong("reportCount") ?: 0L,
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private fun DocumentSnapshot.toAnswer(doubtId: String): DoubtAnswer? {
        if (!exists()) return null

        return DoubtAnswer(
            id = id,
            doubtId = doubtId,
            authorId = getString("authorId").orEmpty(),
            authorName = getString("authorName").orEmpty(),
            body = getString("body").orEmpty(),
            imageUrls = (get("imageUrls") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            upvotedBy = (get("upvotedBy") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            score = getLong("score") ?: 0L,
            accepted = getBoolean("accepted") == true,
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private companion object {
        const val DOUBTS = "doubts"
        const val ANSWERS = "answers"
        const val USERS = "users"
        const val MAX_TITLE = DoubtRepository.MAX_TITLE
        const val MAX_BODY = DoubtRepository.MAX_BODY
        const val MAX_SUBJECT = DoubtRepository.MAX_SUBJECT
        const val MAX_DEPARTMENT = DoubtRepository.MAX_DEPARTMENT
        const val MAX_IMAGES = DoubtRepository.MAX_IMAGES
        const val MAX_ANSWER_IMAGES = DoubtRepository.MAX_ANSWER_IMAGES
        const val MAX_IMAGE_LINK = DoubtRepository.MAX_IMAGE_LINK
        const val ANSWER_LIMIT = DoubtRepository.ANSWER_LIMIT
        const val MY_LIST_LIMIT = DoubtRepository.MY_LIST_LIMIT
        val SEMESTERS = 1..8
    }
}
