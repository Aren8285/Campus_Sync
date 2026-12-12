package com.campussync.app.data.model

/** The shape of a career post. */
enum class CareerKind(val wireValue: String, val label: String) {
    Advice("advice", "Advice"),
    Ama("ama", "Ask me anything"),
    Story("story", "Story");

    companion object {
        fun fromWire(value: String?): CareerKind =
            entries.firstOrNull { it.wireValue == value } ?: Advice
    }
}

/**
 * A career note written by an alumnus.
 *
 * Firestore path: /careerPosts/{postId}
 */
data class CareerPost(
    val id: String = "",
    val collegeId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val title: String = "",
    val body: String = "",
    val kind: CareerKind = CareerKind.Advice,
    val upvotedBy: List<String> = emptyList(),
    val score: Long = 0L,
    val commentCount: Long = 0L,
    val createdAt: Long? = null
) {
    fun hasUpvoted(uid: String): Boolean = uid.isNotBlank() && uid in upvotedBy
}

/** Firestore path: /careerPosts/{postId}/comments/{commentId} */
data class CareerComment(
    val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val body: String = "",
    val createdAt: Long? = null
)
