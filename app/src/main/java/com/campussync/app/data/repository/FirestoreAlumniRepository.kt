package com.campussync.app.data.repository

import com.campussync.app.data.model.AlumniDraft
import com.campussync.app.data.model.AlumniProfile
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.MentorRequest
import com.campussync.app.data.model.MentorRequestStatus
import com.campussync.app.domain.repository.AlumniCursor
import com.campussync.app.domain.repository.AlumniPage
import com.campussync.app.domain.repository.AlumniRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreAlumniRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val safetyRepository: SafetyRepository
) : AlumniRepository {

    private val profiles = firestore.collection(ALUMNI_PROFILES)
    private val requests = firestore.collection(MENTOR_REQUESTS)
    private val users = firestore.collection(USERS)

    override suspend fun getDirectory(
        industry: String?,
        mentorOnly: Boolean,
        cursor: AlumniCursor?
    ): AlumniPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            var query: Query = profiles.whereEqualTo("collegeId", collegeId)

            // The screen allows one filter at a time.
            val cleanIndustry = industry?.trim()?.lowercase().orEmpty()
            when {
                mentorOnly -> query = query.whereEqualTo("openToMentor", true)
                cleanIndustry.isNotBlank() -> query = query.whereEqualTo("industry", cleanIndustry)
            }

            query = query.orderBy("name", Query.Direction.ASCENDING)
            cursor?.let { query = query.startAfter(it.name) }

            val snapshot = query.limit(AlumniRepository.PAGE_SIZE.toLong()).get().awaitResult()
            val blocked = blockedUids()
            val page = snapshot.documents
                .map { it.toAlumniProfile() }
                .filter { it.uid !in blocked }
            val last = snapshot.documents.lastOrNull()?.getString("name")
            val next = if (snapshot.documents.size == AlumniRepository.PAGE_SIZE && !last.isNullOrBlank()) {
                AlumniCursor(last)
            } else {
                null
            }

            return AlumniPage(page, next)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't load the alumni directory.")
        }
    }

    override suspend fun getProfile(uid: String): AlumniProfile? {
        requireUid()
        if (uid.isBlank()) return null

        return try {
            val snapshot = profiles.document(uid).get().awaitResult()
            if (snapshot.exists()) snapshot.toAlumniProfile() else null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this alumni profile.")
        }
    }

    override suspend fun getMyProfile(): AlumniProfile? {
        val uid = requireUid()

        return try {
            val snapshot = profiles.document(uid).get().awaitResult()
            if (snapshot.exists()) snapshot.toAlumniProfile() else null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your alumni profile.")
        }
    }

    override suspend fun saveProfile(draft: AlumniDraft) {
        val uid = requireUid()

        try {
            val profile = users.document(uid).get().awaitResult()
            val role = profile.getString("role").orEmpty()
            if (role != ROLE_ALUMNI) {
                throw AppException("Alumni profiles are available after graduation.")
            }

            val clean = validate(draft)
            val collegeId = profile.getString("collegeId").orEmpty()
            if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")

            val reference = profiles.document(uid)
            val fields = mapOf(
                "company" to clean.company,
                "jobTitle" to clean.jobTitle,
                "industry" to clean.industry,
                "location" to clean.location,
                "expertise" to clean.expertise,
                "bio" to clean.bio,
                "linkedinUrl" to clean.linkedinUrl,
                "openToMentor" to clean.openToMentor,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (reference.get().awaitResult().exists()) {
                reference.update(fields).awaitCompletion()
            } else {
                reference.set(
                    fields + mapOf(
                        "uid" to uid,
                        "collegeId" to collegeId,
                        "name" to profile.getString("name").orEmpty(),
                        "username" to profile.getString("username").orEmpty(),
                        "graduationYear" to (profile.getLong("graduationYear") ?: 0L),
                        "department" to profile.getString("department").orEmpty(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).awaitCompletion()
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save your alumni profile.")
        }
    }

    override suspend fun requestMentorship(
        mentor: AlumniProfile,
        topic: String,
        message: String
    ) {
        val uid = requireUid()

        val cleanTopic = topic.trim()
        val cleanMessage = message.trim()
        if (cleanTopic.isEmpty()) throw AppException("Add a topic for the request.")
        if (cleanTopic.length > AlumniRepository.MAX_TOPIC) {
            throw AppException("Topics can be up to ${AlumniRepository.MAX_TOPIC} characters.")
        }
        if (cleanMessage.length > AlumniRepository.MAX_MESSAGE) {
            throw AppException("Messages can be up to ${AlumniRepository.MAX_MESSAGE} characters.")
        }

        try {
            val profile = users.document(uid).get().awaitResult()
            if (profile.getString("role") != ROLE_STUDENT) {
                throw AppException("Only current students can request mentorship.")
            }
            if (profile.getString("collegeId") != mentor.collegeId) {
                throw AppException("You can only ask alumni from your college.")
            }
            if (mentor.uid == uid) throw AppException("You can't request mentorship from yourself.")
            if (!mentor.openToMentor) {
                throw AppException("This alumnus isn't taking mentorship requests.")
            }

            // Rules cannot count pending requests across documents, so this limit
            // lives in the app only.
            val pending = getSentRequests().count {
                it.status == MentorRequestStatus.Pending
            }
            if (pending >= AlumniRepository.MAX_PENDING) {
                throw AppException(
                    "You already have ${AlumniRepository.MAX_PENDING} pending requests. " +
                        "Wait for a reply or cancel one."
                )
            }

            requests.add(
                mapOf(
                    "collegeId" to mentor.collegeId,
                    "mentorId" to mentor.uid,
                    "studentId" to uid,
                    "mentorName" to mentor.name,
                    "studentName" to profile.getString("name").orEmpty(),
                    "topic" to cleanTopic,
                    "message" to cleanMessage,
                    "status" to MentorRequestStatus.Pending.wireValue,
                    "sessionNote" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't send the mentorship request.")
        }
    }

    override suspend fun getSentRequests(): List<MentorRequest> {
        val uid = requireUid()

        return try {
            requests
                .whereEqualTo("studentId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(AlumniRepository.LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .map { it.toMentorRequest() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your mentorship requests.")
        }
    }

    override suspend fun getReceivedRequests(): List<MentorRequest> {
        val uid = requireUid()

        return try {
            requests
                .whereEqualTo("mentorId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(AlumniRepository.LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .map { it.toMentorRequest() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load mentorship requests.")
        }
    }

    override suspend fun respond(requestId: String, accept: Boolean) {
        requireUid()
        try {
            requests.document(requestId).update(
                mapOf(
                    "status" to if (accept) {
                        MentorRequestStatus.Accepted.wireValue
                    } else {
                        MentorRequestStatus.Declined.wireValue
                    },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update this request.")
        }
    }

    override suspend fun complete(requestId: String, note: String) {
        requireUid()
        val cleanNote = note.trim()
        if (cleanNote.length > AlumniRepository.MAX_SESSION_NOTE) {
            throw AppException(
                "Notes can be up to ${AlumniRepository.MAX_SESSION_NOTE} characters."
            )
        }

        try {
            requests.document(requestId).update(
                mapOf(
                    "status" to MentorRequestStatus.Completed.wireValue,
                    "sessionNote" to cleanNote,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't complete this mentorship.")
        }
    }

    override suspend fun cancel(requestId: String) {
        requireUid()
        try {
            requests.document(requestId).update(
                mapOf(
                    "status" to MentorRequestStatus.Cancelled.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't cancel this request.")
        }
    }

    private fun validate(draft: AlumniDraft): AlumniDraft {
        val company = draft.company.trim()
        val jobTitle = draft.jobTitle.trim()
        val industry = draft.industry.trim().lowercase()
        val location = draft.location.trim()
        val bio = draft.bio.trim()
        val linkedin = draft.linkedinUrl.trim()
        val expertise = draft.expertise
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()

        if (company.length > 80) throw AppException("Companies can be up to 80 characters.")
        if (jobTitle.length > 80) throw AppException("Job titles can be up to 80 characters.")
        if (industry.length > 60) throw AppException("Industries can be up to 60 characters.")
        if (location.length > 80) throw AppException("Locations can be up to 80 characters.")
        if (bio.length > 500) throw AppException("Bios can be up to 500 characters.")
        if (expertise.size > AlumniRepository.MAX_EXPERTISE) {
            throw AppException("List at most ${AlumniRepository.MAX_EXPERTISE} areas of expertise.")
        }
        if (linkedin.length > 200) throw AppException("Links can be up to 200 characters.")
        if (linkedin.isNotEmpty() && !linkedin.startsWith("https://")) {
            throw AppException("LinkedIn links must start with https://.")
        }

        return draft.copy(
            company = company,
            jobTitle = jobTitle,
            industry = industry,
            location = location,
            expertise = expertise,
            bio = bio,
            linkedinUrl = linkedin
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

    private fun DocumentSnapshot.toAlumniProfile(): AlumniProfile = AlumniProfile(
        uid = id,
        collegeId = getString("collegeId").orEmpty(),
        name = getString("name").orEmpty(),
        username = getString("username").orEmpty(),
        company = getString("company").orEmpty(),
        jobTitle = getString("jobTitle").orEmpty(),
        industry = getString("industry").orEmpty(),
        location = getString("location").orEmpty(),
        expertise = (get("expertise") as? List<*>)?.filterIsInstance<String>().orEmpty(),
        bio = getString("bio").orEmpty(),
        linkedinUrl = getString("linkedinUrl").orEmpty(),
        openToMentor = getBoolean("openToMentor") == true,
        graduationYear = (getLong("graduationYear") ?: 0L).toInt(),
        department = getString("department").orEmpty(),
        createdAt = getTimestamp("createdAt")?.toDate()?.time,
        updatedAt = getTimestamp("updatedAt")?.toDate()?.time
    )

    private fun DocumentSnapshot.toMentorRequest(): MentorRequest = MentorRequest(
        id = id,
        collegeId = getString("collegeId").orEmpty(),
        mentorId = getString("mentorId").orEmpty(),
        studentId = getString("studentId").orEmpty(),
        mentorName = getString("mentorName").orEmpty(),
        studentName = getString("studentName").orEmpty(),
        topic = getString("topic").orEmpty(),
        message = getString("message").orEmpty(),
        status = MentorRequestStatus.fromWire(getString("status")),
        sessionNote = getString("sessionNote").orEmpty(),
        createdAt = getTimestamp("createdAt")?.toDate()?.time,
        updatedAt = getTimestamp("updatedAt")?.toDate()?.time
    )

    private companion object {
        const val ALUMNI_PROFILES = "alumniProfiles"
        const val MENTOR_REQUESTS = "mentorRequests"
        const val USERS = "users"
        const val ROLE_ALUMNI = "alumni"
        const val ROLE_STUDENT = "student"
    }
}
