package com.campussync.app.data.model

/** Whether a doubt still needs an answer. */
enum class DoubtStatus(val wireValue: String) {
    Open("open"),
    Solved("solved");

    companion object {
        fun fromWire(value: String?): DoubtStatus =
            entries.firstOrNull { it.wireValue == value } ?: Open
    }
}

/**
 * A question asked by a student in the Learn tab.
 *
 * Firestore path: /doubts/{doubtId}
 */
data class Doubt(
    val id: String = "",
    val collegeId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val title: String = "",
    val body: String = "",
    val subject: String = "",
    val department: String = "",
    val semester: Int = 1,
    val imageUrls: List<String> = emptyList(),
    val status: DoubtStatus = DoubtStatus.Open,
    val acceptedAnswerId: String? = null,
    val answerCount: Long = 0L,
    val upvotedBy: List<String> = emptyList(),
    val score: Long = 0L,
    val reportCount: Long = 0L,
    val createdAt: Long? = null
) {
    fun isUpvotedBy(uid: String): Boolean = uid.isNotEmpty() && uid in upvotedBy
}

/** One answer under a doubt. Firestore path: /doubts/{doubtId}/answers/{answerId} */
data class DoubtAnswer(
    val id: String = "",
    val doubtId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val body: String = "",
    val imageUrls: List<String> = emptyList(),
    val upvotedBy: List<String> = emptyList(),
    val score: Long = 0L,
    val accepted: Boolean = false,
    val createdAt: Long? = null
) {
    fun isUpvotedBy(uid: String): Boolean = uid.isNotEmpty() && uid in upvotedBy
}

/** What the ask-a-doubt form collects. */
data class DoubtDraft(
    val title: String,
    val body: String,
    val subject: String,
    val department: String,
    val semester: Int,
    val imageUrls: List<String>
)

/** What the answer box collects. */
data class AnswerDraft(
    val body: String,
    val imageUrls: List<String>
)
