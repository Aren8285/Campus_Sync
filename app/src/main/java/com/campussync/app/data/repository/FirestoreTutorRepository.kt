package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.TutorDraft
import com.campussync.app.data.model.TutorMode
import com.campussync.app.data.model.TutorProfile
import com.campussync.app.data.model.TutorRequest
import com.campussync.app.data.model.TutorRequestDraft
import com.campussync.app.data.model.TutorRequestStatus
import com.campussync.app.data.model.TutorReview
import com.campussync.app.data.model.UserProfile
import com.campussync.app.core.karma.KarmaReason
import com.campussync.app.domain.repository.TutorCursor
import com.campussync.app.domain.repository.TutorPage
import com.campussync.app.domain.repository.TutorRepository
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
class FirestoreTutorRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val karmaAwarder: KarmaAwarder
) : TutorRepository {

    private val tutors = firestore.collection(TUTORS)
    private val requests = firestore.collection(TUTOR_REQUESTS)
    private val reviews = firestore.collection(TUTOR_REVIEWS)
    private val users = firestore.collection(USERS)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getTutors(
        subject: String?,
        cursor: TutorCursor?,
        pageSize: Int
    ): TutorPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            var query: Query = tutors
                .whereEqualTo("collegeId", collegeId)
                .whereEqualTo("active", true)

            subject?.takeIf { it.isNotBlank() }?.let {
                query = query.whereArrayContains("subjects", it)
            }

            query = query.orderBy("createdAt", Query.Direction.DESCENDING)

            cursor?.let {
                query = query.startAfter(Timestamp(Date(it.createdAt)))
            }

            val page = query.limit(pageSize.toLong()).get().awaitResult()
            val mapped = page.documents.mapNotNull { it.toTutor() }
            val last = mapped.lastOrNull()
            val nextCursor = if (mapped.size >= pageSize && last != null) {
                TutorCursor(createdAt = last.createdAt ?: 0L)
            } else {
                null
            }

            return TutorPage(tutors = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the tutors.")
        }
    }

    override suspend fun getTutor(uid: String): TutorProfile? {
        requireUid()

        return try {
            tutors.document(uid).get().awaitResult().toTutor()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this tutor.")
        }
    }

    override suspend fun getMyTutorProfile(): TutorProfile? {
        val uid = requireUid()

        return try {
            tutors.document(uid).get().awaitResult().toTutor()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your tutor profile.")
        }
    }

    override suspend fun saveTutorProfile(profile: UserProfile, draft: TutorDraft) {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val clean = validateProfile(draft)

        val reference = tutors.document(uid)
        val fields = mapOf<String, Any>(
            "subjects" to clean.subjects,
            "bio" to clean.bio,
            "availability" to clean.availability,
            "mode" to clean.mode.wireValue,
            "active" to clean.active
        )

        try {
            val snapshot = reference.get().awaitResult()

            if (snapshot.exists()) {
                reference.update(fields).awaitCompletion()
            } else {
                reference.set(
                    fields + mapOf(
                        "collegeId" to collegeId,
                        "name" to profile.name,
                        "username" to profile.username,
                        "sessionsCompleted" to 0L,
                        "ratingSum" to 0L,
                        "ratingCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).awaitCompletion()
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't save your tutor profile.")
        }
    }

    override suspend fun requestSession(
        tutor: TutorProfile,
        student: UserProfile,
        draft: TutorRequestDraft
    ): String {
        val uid = requireUid()
        collegeIdOf(uid)

        if (!tutor.active) throw AppException("This tutor is not taking requests right now.")
        if (tutor.id == uid) throw AppException("You can't request a session from yourself.")

        val subject = draft.subject.trim()
        if (subject.isBlank()) throw AppException("Pick the subject you need help with.")
        if (subject.length > MAX_SUBJECT) {
            throw AppException("Subjects can be up to $MAX_SUBJECT characters.")
        }

        val message = draft.message.trim()
        if (message.length > MAX_MESSAGE) {
            throw AppException("Messages can be up to $MAX_MESSAGE characters.")
        }

        val preferredTime = draft.preferredTime.trim()
        if (preferredTime.length > MAX_PREFERRED_TIME) {
            throw AppException("Preferred times can be up to $MAX_PREFERRED_TIME characters.")
        }

        try {
            // Rules cannot count pending requests across documents, so the app is
            // the only place this limit is checked.
            val pending = getSentRequests().count {
                it.status == TutorRequestStatus.Pending
            }
            if (pending >= MAX_PENDING) {
                throw AppException(
                    "You already have $MAX_PENDING pending requests. " +
                        "Wait for a reply or cancel one first."
                )
            }

            val reference = requests.document()
            reference.set(
                mapOf(
                    "collegeId" to tutor.collegeId,
                    "tutorId" to tutor.id,
                    "studentId" to uid,
                    "studentName" to student.name,
                    "tutorName" to tutor.name,
                    "subject" to subject,
                    "message" to message,
                    "preferredTime" to preferredTime,
                    "status" to TutorRequestStatus.Pending.wireValue,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()

            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't send this request.")
        }
    }

    override suspend fun getSentRequests(): List<TutorRequest> {
        val uid = requireUid()

        try {
            return requests
                .whereEqualTo("studentId", uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toRequest() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your requests.")
        }
    }

    override suspend fun getReceivedRequests(): List<TutorRequest> {
        val uid = requireUid()

        try {
            return requests
                .whereEqualTo("tutorId", uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toRequest() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the requests.")
        }
    }

    override suspend fun respond(requestId: String, accept: Boolean) {
        requireUid()

        try {
            requests.document(requestId).update(
                mapOf(
                    "status" to if (accept) {
                        TutorRequestStatus.Accepted.wireValue
                    } else {
                        TutorRequestStatus.Declined.wireValue
                    },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update this request.")
        }
    }

    override suspend fun completeRequest(requestId: String) {
        requireUid()

        try {
            val request = requests.document(requestId).get().awaitResult()
            val tutorId = request.getString("tutorId")
            if (!request.exists() || tutorId.isNullOrBlank()) {
                throw AppException("This request is no longer available.")
            }

            val batch = firestore.batch()
            batch.update(
                requests.document(requestId),
                mapOf(
                    "status" to TutorRequestStatus.Completed.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                tutors.document(tutorId),
                "sessionsCompleted",
                FieldValue.increment(1)
            )
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't complete this session.")
        }
    }

    override suspend fun cancelRequest(requestId: String) {
        requireUid()

        try {
            requests.document(requestId).update(
                mapOf(
                    "status" to TutorRequestStatus.Cancelled.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't cancel this request.")
        }
    }

    override suspend fun rateTutor(request: TutorRequest, value: Int, comment: String) {
        requireUid()
        if (value !in MIN_RATING..MAX_RATING) {
            throw AppException("Ratings go from 1 to 5 stars.")
        }

        val trimmed = comment.trim()
        if (trimmed.length > MAX_COMMENT) {
            throw AppException("Comments can be up to $MAX_COMMENT characters.")
        }

        try {
            val batch = firestore.batch()
            batch.set(
                reviews.document(request.id),
                mapOf(
                    "tutorId" to request.tutorId,
                    "studentId" to request.studentId,
                    "value" to value.toLong(),
                    "comment" to trimmed,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                tutors.document(request.tutorId),
                mapOf(
                    "ratingSum" to FieldValue.increment(value.toLong()),
                    "ratingCount" to FieldValue.increment(1)
                )
            )

            // The tutor earns session karma when the student reviews the session.
            karmaAwarder.award(
                batch = batch,
                receiverId = request.tutorId,
                collegeId = request.collegeId,
                reason = KarmaReason.TutorSessionCompleted,
                refType = "tutor_request",
                refId = request.id
            )

            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't save your review.")
        }
    }

    override suspend fun getReview(requestId: String): TutorReview? {
        requireUid()

        return try {
            val snapshot = reviews.document(requestId).get().awaitResult()
            if (!snapshot.exists()) return null

            TutorReview(
                id = snapshot.id,
                tutorId = snapshot.getString("tutorId").orEmpty(),
                studentId = snapshot.getString("studentId").orEmpty(),
                value = (snapshot.getLong("value") ?: 0L).toInt(),
                comment = snapshot.getString("comment").orEmpty(),
                createdAt = snapshot.getTimestamp("createdAt")?.toDate()?.time
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this review.")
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

    private fun validateProfile(draft: TutorDraft): TutorDraft {
        val subjects = draft.subjects
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (subjects.size > MAX_SUBJECTS) {
            throw AppException("List at most $MAX_SUBJECTS subjects.")
        }
        if (subjects.any { it.length > MAX_SUBJECT }) {
            throw AppException("Subjects can be up to $MAX_SUBJECT characters.")
        }

        val bio = draft.bio.trim()
        if (bio.length > MAX_BIO) {
            throw AppException("Bios can be up to $MAX_BIO characters.")
        }

        val availability = draft.availability.trim()
        if (availability.length > MAX_AVAILABILITY) {
            throw AppException("Availability can be up to $MAX_AVAILABILITY characters.")
        }

        return draft.copy(subjects = subjects, bio = bio, availability = availability)
    }

    private fun DocumentSnapshot.toTutor(): TutorProfile? {
        if (!exists()) return null

        return TutorProfile(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            name = getString("name").orEmpty(),
            username = getString("username").orEmpty(),
            subjects = (get("subjects") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            bio = getString("bio").orEmpty(),
            availability = getString("availability").orEmpty(),
            mode = TutorMode.fromWire(getString("mode")),
            active = getBoolean("active") != false,
            sessionsCompleted = getLong("sessionsCompleted") ?: 0L,
            ratingSum = getLong("ratingSum") ?: 0L,
            ratingCount = getLong("ratingCount") ?: 0L,
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private fun DocumentSnapshot.toRequest(): TutorRequest? {
        if (!exists()) return null

        return TutorRequest(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            tutorId = getString("tutorId").orEmpty(),
            studentId = getString("studentId").orEmpty(),
            studentName = getString("studentName").orEmpty(),
            tutorName = getString("tutorName").orEmpty(),
            subject = getString("subject").orEmpty(),
            message = getString("message").orEmpty(),
            preferredTime = getString("preferredTime").orEmpty(),
            status = TutorRequestStatus.fromWire(getString("status")),
            createdAt = getTimestamp("createdAt")?.toDate()?.time,
            updatedAt = getTimestamp("updatedAt")?.toDate()?.time
        )
    }

    private companion object {
        const val TUTORS = "tutors"
        const val TUTOR_REQUESTS = "tutorRequests"
        const val TUTOR_REVIEWS = "tutorReviews"
        const val USERS = "users"
        const val MAX_SUBJECTS = TutorRepository.MAX_SUBJECTS
        const val MAX_SUBJECT = TutorRepository.MAX_SUBJECT
        const val MAX_BIO = TutorRepository.MAX_BIO
        const val MAX_AVAILABILITY = TutorRepository.MAX_AVAILABILITY
        const val MAX_MESSAGE = TutorRepository.MAX_MESSAGE
        const val MAX_PREFERRED_TIME = TutorRepository.MAX_PREFERRED_TIME
        const val MAX_COMMENT = TutorRepository.MAX_COMMENT
        const val MAX_PENDING = TutorRepository.MAX_PENDING
        const val LIST_LIMIT = TutorRepository.LIST_LIMIT
        const val MIN_RATING = 1
        const val MAX_RATING = 5
    }
}
