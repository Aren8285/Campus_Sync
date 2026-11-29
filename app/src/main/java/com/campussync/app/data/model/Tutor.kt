package com.campussync.app.data.model

/** How a tutor meets students. */
enum class TutorMode(val wireValue: String, val label: String) {
    Online("online", "Online"),
    InPerson("in_person", "In person"),
    Both("both", "Online or in person");

    companion object {
        fun fromWire(value: String?): TutorMode =
            entries.firstOrNull { it.wireValue == value } ?: Online
    }
}

/** The life of a tutoring request. Rules allow only these transitions. */
enum class TutorRequestStatus(val wireValue: String, val label: String) {
    Pending("pending", "Pending"),
    Accepted("accepted", "Accepted"),
    Declined("declined", "Declined"),
    Completed("completed", "Completed"),
    Cancelled("cancelled", "Cancelled");

    companion object {
        fun fromWire(value: String?): TutorRequestStatus =
            entries.firstOrNull { it.wireValue == value } ?: Pending
    }
}

/**
 * A student's offer to tutor. One document per student.
 *
 * Firestore path: /tutors/{uid}
 */
data class TutorProfile(
    val id: String = "",
    val collegeId: String = "",
    val name: String = "",
    val username: String = "",
    val subjects: List<String> = emptyList(),
    val bio: String = "",
    val availability: String = "",
    val mode: TutorMode = TutorMode.Online,
    val active: Boolean = true,
    val sessionsCompleted: Long = 0L,
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L,
    val createdAt: Long? = null
) {
    val averageRating: Double
        get() = if (ratingCount > 0L) ratingSum.toDouble() / ratingCount else 0.0

    fun hasSubject(subject: String): Boolean =
        subjects.any { it.equals(subject, ignoreCase = true) }
}

/** Firestore path: /tutorRequests/{requestId} */
data class TutorRequest(
    val id: String = "",
    val collegeId: String = "",
    val tutorId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val tutorName: String = "",
    val subject: String = "",
    val message: String = "",
    val preferredTime: String = "",
    val status: TutorRequestStatus = TutorRequestStatus.Pending,
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

/** Firestore path: /tutorReviews/{requestId}; one review per completed request. */
data class TutorReview(
    val id: String = "",
    val tutorId: String = "",
    val studentId: String = "",
    val value: Int = 0,
    val comment: String = "",
    val createdAt: Long? = null
)

/** What the become-a-tutor form collects. Counters and identity come from the profile. */
data class TutorDraft(
    val subjects: List<String>,
    val bio: String,
    val availability: String,
    val mode: TutorMode,
    val active: Boolean
)

/** What the request-a-session form collects. */
data class TutorRequestDraft(
    val subject: String,
    val message: String,
    val preferredTime: String
)
