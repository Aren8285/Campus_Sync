package com.campussync.app.domain.repository

import com.campussync.app.data.model.TutorDraft
import com.campussync.app.data.model.TutorProfile
import com.campussync.app.data.model.TutorRequest
import com.campussync.app.data.model.TutorRequestDraft
import com.campussync.app.data.model.TutorReview
import com.campussync.app.data.model.UserProfile

data class TutorCursor(val createdAt: Long = 0L)

data class TutorPage(
    val tutors: List<TutorProfile>,
    val nextCursor: TutorCursor?
)

interface TutorRepository {
    /** Active, same-college tutors; [subject] narrows to one subject. */
    suspend fun getTutors(
        subject: String?,
        cursor: TutorCursor?,
        pageSize: Int = PAGE_SIZE
    ): TutorPage

    suspend fun getTutor(uid: String): TutorProfile?

    /** The caller's own tutor profile, when they have one. */
    suspend fun getMyTutorProfile(): TutorProfile?

    suspend fun saveTutorProfile(profile: UserProfile, draft: TutorDraft)

    /** Creates a pending request, refusing more than three pending ones. */
    suspend fun requestSession(
        tutor: TutorProfile,
        student: UserProfile,
        draft: TutorRequestDraft
    ): String

    suspend fun getSentRequests(): List<TutorRequest>

    suspend fun getReceivedRequests(): List<TutorRequest>

    suspend fun respond(requestId: String, accept: Boolean)

    suspend fun completeRequest(requestId: String)

    suspend fun cancelRequest(requestId: String)

    /** Writes the review and moves the tutor's rating counters in one batch. */
    suspend fun rateTutor(request: TutorRequest, value: Int, comment: String)

    suspend fun getReview(requestId: String): TutorReview?

    companion object {
        const val PAGE_SIZE = 10
        const val LIST_LIMIT = 20
        const val MAX_PENDING = 3
        const val MAX_SUBJECTS = 8
        const val MAX_SUBJECT = 60
        const val MAX_BIO = 300
        const val MAX_AVAILABILITY = 200
        const val MAX_MESSAGE = 300
        const val MAX_PREFERRED_TIME = 100
        const val MAX_COMMENT = 200
    }
}
