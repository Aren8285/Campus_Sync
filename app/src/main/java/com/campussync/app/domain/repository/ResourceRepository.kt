package com.campussync.app.domain.repository

import com.campussync.app.data.model.ExamType
import com.campussync.app.data.model.ResourceLinkKind
import com.campussync.app.data.model.ResourceType
import com.campussync.app.data.model.ResourceDraft
import com.campussync.app.data.model.StudyResource
import com.campussync.app.data.model.UserProfile

/** How the Learn lists are ordered. */
enum class ResourceSort {
    New,
    Top
}

/**
 * At most one filter is active at a time. This keeps the composite index count
 * small; the supported combinations are listed in `docs/DATA_MODEL.md`.
 */
sealed interface ResourceFilter {
    data class Semester(val value: Int) : ResourceFilter

    data class Subject(val value: String) : ResourceFilter

    data class ExamYear(val value: Int) : ResourceFilter

    data class ExamTypeFilter(val value: ExamType) : ResourceFilter
}

/**
 * Cursor for the next page. New and Top sort by time, Top also by score, and a
 * title search orders by title.
 */
data class ResourceCursor(
    val title: String? = null,
    val score: Long = 0L,
    val createdAt: Long = 0L
)

data class ResourcePage(
    val resources: List<StudyResource>,
    val nextCursor: ResourceCursor?
)

interface ResourceRepository {
    /**
     * One Learn list page. [search] is a title prefix and, when set, replaces the
     * filter and sort because Firestore must order a prefix range by title.
     */
    suspend fun getResources(
        type: ResourceType,
        filter: ResourceFilter?,
        sort: ResourceSort,
        search: String,
        cursor: ResourceCursor?,
        pageSize: Int = PAGE_SIZE
    ): ResourcePage

    suspend fun getResource(resourceId: String): StudyResource?

    suspend fun createResource(author: UserProfile, draft: ResourceDraft): String

    suspend fun deleteResource(resourceId: String)

    /** Toggles the caller's upvote in one transaction. */
    suspend fun setUpvoted(resourceId: String, upvoted: Boolean)

    /** Saves a 1–5 rating and moves the two counters in one transaction. */
    suspend fun setRating(resourceId: String, value: Int)

    suspend fun getMyRating(resourceId: String): Int?

    suspend fun setBookmarked(resource: StudyResource, bookmarked: Boolean)

    suspend fun isBookmarked(resourceId: String): Boolean

    /** The caller's own uploads, newest first. */
    suspend fun getMyResources(): List<StudyResource>

    /** The caller's saved resources, newest saved first. */
    suspend fun getBookmarkedResources(): List<StudyResource>

    companion object {
        const val PAGE_SIZE = 10
        const val MAX_TAGS = 5
        const val MAX_TITLE = 100
        const val MAX_DESCRIPTION = 500
        const val MAX_SUBJECT = 60
        const val MAX_DEPARTMENT = 60
        const val MAX_LINK = 500
        val SEMESTERS = 1..8
        val LINK_KINDS = ResourceLinkKind.entries
    }
}
