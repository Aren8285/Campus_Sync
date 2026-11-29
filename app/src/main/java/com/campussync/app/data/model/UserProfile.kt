package com.campussync.app.data.model

/**
 * A student profile.
 *
 * Firestore path: /users/{uid}
 */
data class UserProfile(
    val uid: String = "",
    val name: String = "",
    val username: String = "",
    val collegeId: String = "",
    val department: String = "",
    val year: String = "",
    val graduationYear: Int = 0,
    /** 1-12; defaults to May for profiles saved before this field existed. */
    val graduationMonth: Int = 5,
    val bio: String = "",
    val avatarUrl: String = "",
    val skills: List<String> = emptyList(),
    val interests: List<String> = emptyList(),
    val role: String = "student",
    val badges: List<String> = emptyList(),
    val karma: Long = 0L,
    /** Cosmetic flair wire value, empty when none is chosen. */
    val flair: String = "",
    /** Optional emergency contact, shown with a Campus SOS alert. */
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    /** Set when the app converts the account to alumni after graduation. */
    val alumniSince: Long? = null,
    val createdAt: Long? = null
) {
    /**
     * Security staff and admins can see SOS alerts and moderate their college.
     * Both the role and the badge are granted in the Firebase console only.
     */
    val isModerator: Boolean
        get() = role == "admin" || badges.contains("security")
}

/**
 * The fields the owner is allowed to change after onboarding.
 *
 * College, role, badges, and karma are intentionally absent.
 */
data class ProfileUpdate(
    val name: String,
    val username: String,
    val department: String,
    val year: String,
    val graduationYear: Int,
    val graduationMonth: Int,
    val bio: String,
    val avatarUrl: String,
    val skills: List<String>,
    val interests: List<String>,
    val emergencyContactName: String,
    val emergencyContactPhone: String
)
