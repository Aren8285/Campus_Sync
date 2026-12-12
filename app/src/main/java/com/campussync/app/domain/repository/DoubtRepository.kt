package com.campussync.app.domain.repository

import com.campussync.app.data.model.AnswerDraft
import com.campussync.app.data.model.Doubt
import com.campussync.app.data.model.DoubtAnswer
import com.campussync.app.data.model.DoubtDraft
import com.campussync.app.data.model.UserProfile

/** How the doubts list is ordered. */
enum class DoubtSort {
    New,
    Top
}

/** At most one extra filter besides the Open/Solved chips, to keep indexes few. */
sealed interface DoubtFilter {
    data class Semester(val value: Int) : DoubtFilter

    data class Subject(val value: String) : DoubtFilter
}

/** The status chips above the doubts list. */
enum class DoubtStatusFilter(val label: String, val wireValue: String?) {
    Open("Open", "open"),
    Solved("Solved", "solved"),
    All("All", null)
}

/** Next page cursor. Top sorts by score first, so the cursor carries both. */
data class DoubtCursor(
    val score: Long = 0L,
    val createdAt: Long = 0L
)

data class DoubtPage(
    val doubts: List<Doubt>,
    val nextCursor: DoubtCursor?
)

interface DoubtRepository {
    suspend fun getDoubts(
        status: DoubtStatusFilter,
        filter: DoubtFilter?,
        sort: DoubtSort,
        cursor: DoubtCursor?,
        pageSize: Int = PAGE_SIZE
    ): DoubtPage

    suspend fun getDoubt(doubtId: String): Doubt?

    suspend fun createDoubt(author: UserProfile, draft: DoubtDraft): String

    suspend fun deleteDoubt(doubtId: String)

    /** Toggles the caller's upvote in one transaction. */
    suspend fun setUpvoted(doubtId: String, upvoted: Boolean)

    /** Answers with the accepted one first, then by score. */
    suspend fun getAnswers(doubtId: String): List<DoubtAnswer>

    suspend fun addAnswer(doubtId: String, author: UserProfile, draft: AnswerDraft): String

    suspend fun deleteAnswer(doubtId: String, answerId: String)

    suspend fun setAnswerUpvoted(doubtId: String, answerId: String, upvoted: Boolean)

    /** Marks one answer accepted and the doubt solved in one batch. */
    suspend fun acceptAnswer(doubtId: String, answerId: String)

    suspend fun getMyDoubts(): List<Doubt>

    suspend fun getMyAnswers(): List<DoubtAnswer>

    companion object {
        const val PAGE_SIZE = 10
        const val ANSWER_LIMIT = 50
        const val MY_LIST_LIMIT = 20
        const val MAX_TITLE = 120
        const val MAX_BODY = 1_500
        const val MAX_SUBJECT = 60
        const val MAX_DEPARTMENT = 60
        const val MAX_IMAGES = 3
        const val MAX_ANSWER_IMAGES = 2
        const val MAX_IMAGE_LINK = 500
        val SEMESTER_OPTIONS: List<Int> = (1..8).toList()
    }
}
