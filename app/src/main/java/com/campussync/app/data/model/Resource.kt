package com.campussync.app.data.model

/** The three Learn lists. The wire value is stored on every resource. */
enum class ResourceType(val wireValue: String, val label: String) {
    Note("note", "Notes"),
    Pyq("pyq", "PYQs"),
    Resource("resource", "Resources");

    companion object {
        fun fromWire(value: String?): ResourceType =
            entries.firstOrNull { it.wireValue == value } ?: Resource
    }
}

/** What kind of file the external link points at. */
enum class ResourceLinkKind(val wireValue: String, val label: String) {
    Pdf("pdf", "PDF"),
    Doc("doc", "Document"),
    Slides("slides", "Slides"),
    Image("image", "Image"),
    Video("video", "Video"),
    Website("website", "Website"),
    Other("other", "Other");

    companion object {
        fun fromWire(value: String?): ResourceLinkKind =
            entries.firstOrNull { it.wireValue == value } ?: Other
    }
}

/** PYQ-only exam type. Rules require it on PYQs and reject it everywhere else. */
enum class ExamType(val wireValue: String, val label: String) {
    Midterm("midterm", "Midterm"),
    EndSem("endsem", "End semester"),
    Quiz("quiz", "Quiz"),
    Other("other", "Other");

    companion object {
        fun fromWire(value: String?): ExamType? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * A shared study item: a note, a previous-year paper, or a general resource.
 *
 * Firestore path: /resources/{resourceId}
 */
data class StudyResource(
    val id: String = "",
    val collegeId: String = "",
    val type: ResourceType = ResourceType.Note,
    val title: String = "",
    val description: String = "",
    val subject: String = "",
    val department: String = "",
    val semester: Int = 1,
    val linkUrl: String = "",
    val linkKind: ResourceLinkKind = ResourceLinkKind.Pdf,
    val tags: List<String> = emptyList(),
    val authorId: String = "",
    val authorName: String = "",
    val upvotedBy: List<String> = emptyList(),
    val score: Long = 0L,
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L,
    val bookmarkCount: Long = 0L,
    val reportCount: Long = 0L,
    val examYear: Int? = null,
    val examType: ExamType? = null,
    val createdAt: Long? = null
) {
    fun isUpvotedBy(uid: String): Boolean = uid.isNotEmpty() && uid in upvotedBy

    /** 0 when nobody has rated it yet. */
    val averageRating: Double
        get() = if (ratingCount > 0L) ratingSum.toDouble() / ratingCount else 0.0
}

/** The fields a student fills in when uploading. */
data class ResourceDraft(
    val type: ResourceType,
    val title: String,
    val description: String,
    val subject: String,
    val department: String,
    val semester: Int,
    val linkUrl: String,
    val linkKind: ResourceLinkKind,
    val tags: List<String>,
    val examYear: Int?,
    val examType: ExamType?
)
