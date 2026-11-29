package com.campussync.app.domain.repository

import com.campussync.app.data.model.MyPartnerRequest
import com.campussync.app.data.model.PartnerDraft
import com.campussync.app.data.model.PartnerKind
import com.campussync.app.data.model.PartnerPost
import com.campussync.app.data.model.PartnerRequest
import com.campussync.app.data.model.UserProfile

data class PartnerCursor(val createdAt: Long = 0L)

data class PartnerPage(
    val posts: List<PartnerPost>,
    val nextCursor: PartnerCursor?
)

data class StudentCursor(val name: String = "")

data class StudentPage(
    val students: List<UserProfile>,
    val nextCursor: StudentCursor?
)

interface PartnerRepository {
    /** Same-college open and closed posts of one kind, newest first. */
    suspend fun getPosts(
        kind: PartnerKind,
        subject: String?,
        cursor: PartnerCursor?,
        pageSize: Int = PAGE_SIZE
    ): PartnerPage

    suspend fun getPost(postId: String): PartnerPost?

    suspend fun createPost(author: UserProfile, draft: PartnerDraft): String

    suspend fun setStatus(postId: String, open: Boolean)

    suspend fun deletePost(postId: String)

    suspend fun getMyPosts(): List<PartnerPost>

    /** Oldest first, for the post owner. */
    suspend fun getRequests(postId: String): List<PartnerRequest>

    suspend fun getMyRequest(postId: String): PartnerRequest?

    /** Adds one pending request and bumps requestCount in one batch. */
    suspend fun requestToJoin(post: PartnerPost, profile: UserProfile, message: String)

    /** Accepts or declines a pending request; accepting pays the requester karma. */
    suspend fun respond(postId: String, requesterId: String, accept: Boolean)

    /** Withdraws the caller's pending request. */
    suspend fun withdraw(postId: String)

    /** Request plus its post, read in one batched round trip. */
    suspend fun getMyRequests(): List<MyPartnerRequest>

    /** Same-college students who list [skill], ordered by name, 10 per page. */
    suspend fun discoverStudents(
        skill: String,
        cursor: StudentCursor?,
        pageSize: Int = PAGE_SIZE
    ): StudentPage

    companion object {
        const val PAGE_SIZE = 10
        const val MY_LIST_LIMIT = 20
        const val REQUEST_LIMIT = 50
        const val MAX_TITLE = 100
        const val MAX_DESCRIPTION = 500
        const val MAX_SUBJECT = 60
        const val MAX_SKILLS = 6
        const val MAX_SKILL_LENGTH = 30
        const val MAX_AVAILABILITY = 100
        const val MAX_MESSAGE = 300
        const val MIN_TEAM_SIZE = 2
        const val MAX_TEAM_SIZE = 8
    }
}
