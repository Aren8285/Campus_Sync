package com.campussync.app.data.model

/** The categories an event can use. Wire values match the rules and indexes. */
enum class EventCategory(val wireValue: String, val label: String) {
    Tech("tech", "Tech"),
    Cultural("cultural", "Cultural"),
    Sports("sports", "Sports"),
    Workshop("workshop", "Workshop"),
    Career("career", "Career"),
    Other("other", "Other");

    companion object {
        fun fromWire(value: String?): EventCategory =
            entries.firstOrNull { it.wireValue == value } ?: Other
    }
}

/** A "public" event is visible to every college; a "college" event only to its own. */
enum class EventVisibility(val wireValue: String, val label: String) {
    College("college", "My college only"),
    Public("public", "All colleges");

    companion object {
        fun fromWire(value: String?): EventVisibility =
            entries.firstOrNull { it.wireValue == value } ?: College
    }
}

/**
 * A campus event.
 *
 * Firestore path: /events/{eventId}
 */
data class CampusEvent(
    val id: String = "",
    val collegeId: String = "",
    val collegeName: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val title: String = "",
    val description: String = "",
    val category: EventCategory = EventCategory.Other,
    val bannerUrl: String = "",
    val venue: String = "",
    val startsAt: Long = 0L,
    val endsAt: Long = 0L,
    val capacity: Long = 0L,
    val registrationOpen: Boolean = true,
    val visibility: EventVisibility = EventVisibility.College,
    val registeredCount: Long = 0L,
    val createdAt: Long? = null
) {
    fun canManage(profile: UserProfile): Boolean =
        isHost(profile.uid) || (profile.role == "admin" && collegeId.isNotBlank() && profile.collegeId == collegeId)

    fun isHost(uid: String): Boolean = hostId.isNotEmpty() && hostId == uid

    /** A capacity of 0 means unlimited. */
    val isFull: Boolean get() = capacity > 0L && registeredCount >= capacity

    fun hasEnded(now: Long = System.currentTimeMillis()): Boolean = endsAt > 0L && now > endsAt
}

/** The fields a host sets when creating or editing an event. */
data class EventDraft(
    val title: String,
    val description: String,
    val category: EventCategory,
    val bannerUrl: String,
    val venue: String,
    val startsAt: Long,
    val endsAt: Long,
    val capacity: Long,
    val visibility: EventVisibility
)

/**
 * One student's registration for an event.
 *
 * Firestore path: /events/{eventId}/registrations/{uid}
 */
data class EventRegistration(
    val uid: String = "",
    val name: String = "",
    val username: String = "",
    val collegeId: String = "",
    val createdAt: Long? = null,
    val checkedIn: Boolean = false,
    /** Random 12-character code inside the ticket QR. Owner and host only. */
    val checkInCode: String = "",
    val checkedInAt: Long? = null,
    val checkedInBy: String = ""
)
