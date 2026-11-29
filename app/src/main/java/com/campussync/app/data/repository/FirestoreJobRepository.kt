package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.JobDraft
import com.campussync.app.data.model.JobPost
import com.campussync.app.data.model.JobType
import com.campussync.app.domain.repository.JobCursor
import com.campussync.app.domain.repository.JobPage
import com.campussync.app.domain.repository.JobRepository
import com.campussync.app.domain.repository.SafetyRepository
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
class FirestoreJobRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val safetyRepository: SafetyRepository
) : JobRepository {

    private val jobs = firestore.collection(JOB_POSTS)
    private val users = firestore.collection(USERS)

    override suspend fun getJobs(type: JobType?, cursor: JobCursor?): JobPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val blocked = blockedUids()
        val now = System.currentTimeMillis()

        try {
            var query: Query = jobs
                .whereEqualTo("collegeId", collegeId)
                .whereEqualTo("status", STATUS_OPEN)
                .orderBy("createdAt", Query.Direction.DESCENDING)

            type?.let { query = query.whereEqualTo("type", it.wireValue) }
            cursor?.let { query = query.startAfter(Timestamp(Date(it.createdAt))) }

            val snapshot = query.limit(JobRepository.PAGE_SIZE.toLong()).get().awaitResult()
            val mapped = snapshot.documents.map { it.toJobPost() }
            val page = mapped.filter { !it.isExpired(now) && it.authorId !in blocked }
            val last = snapshot.documents.lastOrNull()
                ?.getTimestamp("createdAt")
                ?.toDate()
                ?.time
            val next = if (snapshot.documents.size == JobRepository.PAGE_SIZE && last != null) {
                JobCursor(last)
            } else {
                null
            }

            return JobPage(page, next)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't load jobs.")
        }
    }

    override suspend fun create(draft: JobDraft) {
        val uid = requireUid()
        val clean = validate(draft)

        try {
            val profile = users.document(uid).get().awaitResult()
            val role = profile.getString("role").orEmpty()
            if (role !in POSTING_ROLES) {
                throw AppException("Only alumni, faculty, and admins can post jobs.")
            }
            val collegeId = profile.getString("collegeId").orEmpty()
            if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")

            jobs.add(
                mapOf(
                    "collegeId" to collegeId,
                    "authorId" to uid,
                    "authorName" to profile.getString("name").orEmpty(),
                    "authorRole" to role,
                    "company" to clean.company,
                    "title" to clean.title,
                    "description" to clean.description,
                    "type" to clean.type.wireValue,
                    "location" to clean.location,
                    "applyUrl" to clean.applyUrl,
                    "contactNote" to clean.contactNote,
                    "status" to STATUS_OPEN,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to Timestamp(Date(System.currentTimeMillis() + EXPIRY_MILLIS))
                )
            ).awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't publish this job.")
        }
    }

    override suspend fun close(postId: String) {
        requireUid()
        try {
            jobs.document(postId).update("status", STATUS_CLOSED).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't close this job.")
        }
    }

    override suspend fun delete(postId: String) {
        requireUid()
        try {
            jobs.document(postId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this job.")
        }
    }

    private fun validate(draft: JobDraft): JobDraft {
        val company = draft.company.trim()
        val title = draft.title.trim()
        val description = draft.description.trim()
        val location = draft.location.trim()
        val applyUrl = draft.applyUrl.trim()
        val contactNote = draft.contactNote.trim()

        if (company.isEmpty()) throw AppException("Add the company or organisation.")
        if (company.length > MAX_COMPANY) {
            throw AppException("Companies can be up to $MAX_COMPANY characters.")
        }
        if (title.isEmpty()) throw AppException("Add a job title.")
        if (title.length > MAX_TITLE) {
            throw AppException("Titles can be up to $MAX_TITLE characters.")
        }
        if (description.isEmpty()) throw AppException("Add a description.")
        if (description.length > JobRepository.MAX_DESCRIPTION) {
            throw AppException(
                "Descriptions can be up to ${JobRepository.MAX_DESCRIPTION} characters."
            )
        }
        if (location.length > MAX_LOCATION) {
            throw AppException("Locations can be up to $MAX_LOCATION characters.")
        }
        if (applyUrl.isNotEmpty() && !applyUrl.startsWith("https://")) {
            throw AppException("Application links must start with https://.")
        }
        if (applyUrl.length > MAX_URL) throw AppException("Links can be up to $MAX_URL characters.")
        if (contactNote.length > JobRepository.MAX_CONTACT_NOTE) {
            throw AppException(
                "Contact notes can be up to ${JobRepository.MAX_CONTACT_NOTE} characters."
            )
        }

        return draft.copy(
            company = company,
            title = title,
            description = description,
            location = location,
            applyUrl = applyUrl,
            contactNote = contactNote
        )
    }

    private suspend fun blockedUids(): Set<String> = try {
        safetyRepository.getBlockedUids().toSet()
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        emptySet()
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private suspend fun collegeIdOf(uid: String): String {
        val snapshot = try {
            users.document(uid).get().awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your college.")
        }

        val collegeId = snapshot.getString("collegeId").orEmpty()
        if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")
        return collegeId
    }

    private fun DocumentSnapshot.toJobPost(): JobPost = JobPost(
        id = id,
        collegeId = getString("collegeId").orEmpty(),
        authorId = getString("authorId").orEmpty(),
        authorName = getString("authorName").orEmpty(),
        authorRole = getString("authorRole").orEmpty(),
        company = getString("company").orEmpty(),
        title = getString("title").orEmpty(),
        description = getString("description").orEmpty(),
        type = JobType.fromWire(getString("type")),
        location = getString("location").orEmpty(),
        applyUrl = getString("applyUrl").orEmpty(),
        contactNote = getString("contactNote").orEmpty(),
        status = getString("status").orEmpty().ifBlank { STATUS_OPEN },
        createdAt = getTimestamp("createdAt")?.toDate()?.time,
        expiresAt = getTimestamp("expiresAt")?.toDate()?.time
    )

    private companion object {
        const val JOB_POSTS = "jobPosts"
        const val USERS = "users"
        const val STATUS_OPEN = "open"
        const val STATUS_CLOSED = "closed"
        const val MAX_COMPANY = 80
        const val MAX_TITLE = 100
        const val MAX_LOCATION = 80
        const val MAX_URL = 200
        const val EXPIRY_MILLIS = 60L * 24L * 60L * 60L * 1_000L
        val POSTING_ROLES = listOf("alumni", "faculty", "admin")
    }
}
