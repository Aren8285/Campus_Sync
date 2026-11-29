package com.campussync.app.data.model

/** The kind of opportunity a job post describes. */
enum class JobType(val wireValue: String, val label: String) {
    Internship("internship", "Internship"),
    FullTime("full_time", "Full time"),
    Referral("referral", "Referral");

    companion object {
        fun fromWire(value: String?): JobType =
            entries.firstOrNull { it.wireValue == value } ?: Internship
    }
}

/**
 * A job or internship shared with the college.
 *
 * Firestore path: /jobPosts/{postId}. Expiry is 60 days after creation; the app
 * hides expired posts because rules cannot filter list queries by request time.
 */
data class JobPost(
    val id: String = "",
    val collegeId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorRole: String = "",
    val company: String = "",
    val title: String = "",
    val description: String = "",
    val type: JobType = JobType.Internship,
    val location: String = "",
    val applyUrl: String = "",
    val contactNote: String = "",
    val status: String = "open",
    val createdAt: Long? = null,
    val expiresAt: Long? = null
) {
    val isOpen: Boolean get() = status == "open"

    fun isExpired(now: Long = System.currentTimeMillis()): Boolean =
        expiresAt != null && expiresAt <= now
}

/** What the job form collects. */
data class JobDraft(
    val company: String,
    val title: String,
    val description: String,
    val type: JobType,
    val location: String,
    val applyUrl: String,
    val contactNote: String
)
