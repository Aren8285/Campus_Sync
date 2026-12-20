package com.campussync.app.domain.repository

import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventCategory
import com.campussync.app.data.model.EventDraft
import com.campussync.app.data.model.EventRegistration
import com.campussync.app.data.model.UserProfile
import kotlinx.coroutines.flow.Flow

/** Which slice of events a tab shows. */
enum class EventScope {
    MyCollege,
    Discover
}

/** Cursor for the next page. Events are ordered by start time. */
data class EventCursor(val startsAt: Long)

data class EventPage(
    val events: List<CampusEvent>,
    val nextCursor: EventCursor?
)

interface EventRepository {
    /** Upcoming events only, soonest first, ten per page. */
    suspend fun getEvents(
        scope: EventScope,
        category: EventCategory?,
        cursor: EventCursor?,
        pageSize: Int = PAGE_SIZE
    ): EventPage

    fun observeEvent(eventId: String): Flow<CampusEvent?>

    suspend fun getEvent(eventId: String): CampusEvent?

    suspend fun createEvent(host: UserProfile, draft: EventDraft): String

    suspend fun updateEvent(eventId: String, draft: EventDraft)

    suspend fun setRegistrationOpen(eventId: String, open: Boolean)

    suspend fun deleteEvent(eventId: String)

    /** Writes the registration and moves `registeredCount` by one in one batch. */
    suspend fun register(eventId: String, student: UserProfile)

    suspend fun unregister(eventId: String)

    fun observeMyRegistration(eventId: String): Flow<Boolean>

    /** The caller's own registration, including the ticket code. */
    suspend fun getMyRegistration(eventId: String): EventRegistration?

    /** One student's registration. Rules allow only that student or the host. */
    suspend fun getRegistration(eventId: String, uid: String): EventRegistration?

    /** The event host marks a student checked in, or undoes that check-in. */
    suspend fun setCheckedIn(eventId: String, uid: String, checkedIn: Boolean)

    /** Host only; rules reject this for everyone else. */
    fun observeRegistrations(eventId: String): Flow<List<EventRegistration>>

    /** Upcoming events the student registered for. */
    suspend fun getMyEvents(): List<CampusEvent>

    /** Events the caller hosts, newest start first, for the Report tab. */
    suspend fun getHostedEvents(): List<CampusEvent>

    companion object {
        const val PAGE_SIZE = 10
    }
}
