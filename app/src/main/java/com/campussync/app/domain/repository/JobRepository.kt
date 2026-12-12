package com.campussync.app.domain.repository

import com.campussync.app.data.model.JobDraft
import com.campussync.app.data.model.JobPost
import com.campussync.app.data.model.JobType

data class JobCursor(val createdAt: Long)

data class JobPage(val posts: List<JobPost>, val next: JobCursor?)

/** Job and internship posts shared with a college. */
interface JobRepository {
    /** Open, unexpired posts in the caller's college, newest first. */
    suspend fun getJobs(type: JobType?, cursor: JobCursor?): JobPage

    suspend fun create(draft: JobDraft)

    suspend fun close(postId: String)

    suspend fun delete(postId: String)

    companion object {
        const val PAGE_SIZE = 10
        const val MAX_DESCRIPTION = 1500
        const val MAX_CONTACT_NOTE = 200
    }
}
