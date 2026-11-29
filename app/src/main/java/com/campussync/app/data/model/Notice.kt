package com.campussync.app.data.model

/**
 * A college-wide announcement.
 *
 * Firestore path: /notices/{noticeId}
 */
data class Notice(
    val id: String = "",
    val collegeId: String = "",
    val title: String = "",
    val body: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val pinned: Boolean = false,
    val createdAt: Long? = null
)

/**
 * Admins, faculty, and student-council members write and pin notices. Rules
 * enforce the same check, so this only decides which controls to show.
 */
fun UserProfile.canManageNotices(): Boolean =
    role == "admin" || role == "faculty" || badges.contains(BADGE_STUDENT_COUNCIL)

const val BADGE_STUDENT_COUNCIL = "student_council"
