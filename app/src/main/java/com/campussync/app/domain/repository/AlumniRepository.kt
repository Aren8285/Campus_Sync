package com.campussync.app.domain.repository

import com.campussync.app.data.model.AlumniDraft
import com.campussync.app.data.model.AlumniProfile
import com.campussync.app.data.model.MentorRequest

/** Where the previous alumni directory page ended. Directory sorts by name. */
data class AlumniCursor(val name: String)

data class AlumniPage(val profiles: List<AlumniProfile>, val next: AlumniCursor?)

/** Alumni profiles and mentorship requests. */
interface AlumniRepository {
    /**
     * One page of alumni in the caller's college. Pass either an industry or
     * [mentorOnly], never both: the UI enforces that.
     */
    suspend fun getDirectory(
        industry: String?,
        mentorOnly: Boolean,
        cursor: AlumniCursor?
    ): AlumniPage

    suspend fun getProfile(uid: String): AlumniProfile?

    suspend fun getMyProfile(): AlumniProfile?

    suspend fun saveProfile(draft: AlumniDraft)

    suspend fun requestMentorship(mentor: AlumniProfile, topic: String, message: String)

    suspend fun getSentRequests(): List<MentorRequest>

    suspend fun getReceivedRequests(): List<MentorRequest>

    suspend fun respond(requestId: String, accept: Boolean)

    suspend fun complete(requestId: String, note: String)

    suspend fun cancel(requestId: String)

    companion object {
        const val PAGE_SIZE = 10
        const val LIST_LIMIT = 50
        const val MAX_PENDING = 2
        const val MAX_EXPERTISE = 8
        const val MAX_TOPIC = 100
        const val MAX_MESSAGE = 500
        const val MAX_SESSION_NOTE = 500
    }
}
