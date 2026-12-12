package com.campussync.app.data.model

/**
 * A former student's public alumni profile.
 *
 * Firestore path: /alumniProfiles/{uid}. Only a student whose role is `alumni`
 * can write their own document, and only their college can read it.
 */
data class AlumniProfile(
    val uid: String = "",
    val collegeId: String = "",
    val name: String = "",
    val username: String = "",
    val company: String = "",
    val jobTitle: String = "",
    val industry: String = "",
    val location: String = "",
    val expertise: List<String> = emptyList(),
    val bio: String = "",
    val linkedinUrl: String = "",
    val openToMentor: Boolean = false,
    val graduationYear: Int = 0,
    val department: String = "",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

/** What the alumni profile form collects. Identity comes from the profile. */
data class AlumniDraft(
    val company: String,
    val jobTitle: String,
    val industry: String,
    val location: String,
    val expertise: List<String>,
    val bio: String,
    val linkedinUrl: String,
    val openToMentor: Boolean
)

/** Where a mentorship request stands. Rules allow only these transitions. */
enum class MentorRequestStatus(val wireValue: String, val label: String) {
    Pending("pending", "Pending"),
    Accepted("accepted", "Accepted"),
    Declined("declined", "Declined"),
    Completed("completed", "Completed"),
    Cancelled("cancelled", "Cancelled");

    companion object {
        fun fromWire(value: String?): MentorRequestStatus =
            entries.firstOrNull { it.wireValue == value } ?: Pending
    }
}

/** Firestore path: /mentorRequests/{requestId} */
data class MentorRequest(
    val id: String = "",
    val collegeId: String = "",
    val mentorId: String = "",
    val studentId: String = "",
    val mentorName: String = "",
    val studentName: String = "",
    val topic: String = "",
    val message: String = "",
    val status: MentorRequestStatus = MentorRequestStatus.Pending,
    val sessionNote: String = "",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)
