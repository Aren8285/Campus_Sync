package com.campussync.app.data.model

/** Whether a partner post is for studying or for a project. */
enum class PartnerKind(val wireValue: String, val label: String) {
    Study("study", "Study partners"),
    Project("project", "Project partners");

    companion object {
        fun fromWire(value: String?): PartnerKind =
            entries.firstOrNull { it.wireValue == value } ?: Study
    }
}

/** An open post accepts requests; a closed one stops them. */
enum class PartnerPostStatus(val wireValue: String, val label: String) {
    Open("open", "Open"),
    Closed("closed", "Closed");

    companion object {
        fun fromWire(value: String?): PartnerPostStatus =
            entries.firstOrNull { it.wireValue == value } ?: Open
    }
}

/** A request to join a partner post. */
enum class PartnerRequestStatus(val wireValue: String, val label: String) {
    Pending("pending", "Pending"),
    Accepted("accepted", "Accepted"),
    Declined("declined", "Declined");

    companion object {
        fun fromWire(value: String?): PartnerRequestStatus =
            entries.firstOrNull { it.wireValue == value } ?: Pending
    }
}

/**
 * A study or project partner request, visible to the post's college only.
 *
 * Firestore path: /partnerPosts/{postId}
 */
data class PartnerPost(
    val id: String = "",
    val collegeId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorUsername: String = "",
    val kind: PartnerKind = PartnerKind.Study,
    val title: String = "",
    val description: String = "",
    val subject: String = "",
    val skillsNeeded: List<String> = emptyList(),
    val availability: String = "",
    /** Only project posts carry a team size. */
    val teamSize: Int? = null,
    val status: PartnerPostStatus = PartnerPostStatus.Open,
    val requestCount: Long = 0L,
    val createdAt: Long? = null
)

/**
 * One student's request under a post. The document ID is the requester's UID, so
 * one student can request a post only once.
 *
 * Firestore path: /partnerPosts/{postId}/requests/{uid}
 */
data class PartnerRequest(
    val uid: String = "",
    val name: String = "",
    val username: String = "",
    val message: String = "",
    val status: PartnerRequestStatus = PartnerRequestStatus.Pending,
    val createdAt: Long? = null
)

/** A request plus the post it belongs to, for "My requests". */
data class MyPartnerRequest(
    val request: PartnerRequest,
    val post: PartnerPost?
)

/** What the post form collects. */
data class PartnerDraft(
    val kind: PartnerKind,
    val title: String,
    val description: String,
    val subject: String,
    val skillsNeeded: List<String>,
    val availability: String,
    val teamSize: String
)
