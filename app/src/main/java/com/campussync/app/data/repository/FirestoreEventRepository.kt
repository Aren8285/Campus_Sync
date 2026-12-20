package com.campussync.app.data.repository

import com.campussync.app.core.util.isCampusImage
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CampusEvent
import com.campussync.app.data.model.EventCategory
import com.campussync.app.data.model.EventDraft
import com.campussync.app.data.model.EventRegistration
import com.campussync.app.data.model.EventVisibility
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.EventCursor
import com.campussync.app.domain.repository.EventPage
import com.campussync.app.domain.repository.EventRepository
import com.campussync.app.domain.repository.EventScope
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

@Singleton
class FirestoreEventRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : EventRepository {

    private val events = firestore.collection(EVENTS)
    private val users = firestore.collection(USERS)
    private val colleges = firestore.collection(COLLEGES)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getEvents(
        scope: EventScope,
        category: EventCategory?,
        cursor: EventCursor?,
        pageSize: Int
    ): EventPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            // Upcoming only: the tab lists events that have not started yet.
            var query: Query = events.whereGreaterThan(
                "startsAt",
                Timestamp(Date(System.currentTimeMillis()))
            )

            query = when (scope) {
                EventScope.MyCollege -> query.whereEqualTo("collegeId", collegeId)
                EventScope.Discover -> query.whereEqualTo(
                    "visibility",
                    EventVisibility.Public.wireValue
                )
            }

            if (category != null) {
                query = query.whereEqualTo("category", category.wireValue)
            }

            query = query.orderBy("startsAt", Query.Direction.ASCENDING)
            if (cursor != null) {
                query = query.startAfter(Timestamp(Date(cursor.startsAt)))
            }

            val snapshot = query.limit(pageSize.toLong()).get().awaitResult()
            val mapped = snapshot.documents.mapNotNull { it.toEvent() }
            val nextCursor = if (mapped.size >= pageSize) {
                mapped.lastOrNull()?.startsAt?.let { EventCursor(it) }
            } else {
                null
            }

            return EventPage(events = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the events.")
        }
    }

    override fun observeEvent(eventId: String): Flow<CampusEvent?> = callbackFlow {
        val registration = events.document(eventId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error.toFirestoreException("We couldn't load this event."))
                    return@addSnapshotListener
                }

                trySend(snapshot?.takeIf { it.exists() }?.toEvent())
            }

        awaitClose { registration.remove() }
    }

    override suspend fun getEvent(eventId: String): CampusEvent? {
        if (eventId.isBlank()) return null

        return try {
            events.document(eventId)
                .get()
                .awaitResult()
                .takeIf { it.exists() }
                ?.toEvent()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this event.")
        }
    }

    override suspend fun createEvent(host: UserProfile, draft: EventDraft): String {
        val uid = requireUid()
        if (host.uid != uid) {
            throw AppException("Your profile doesn't match this account. Please log in again.")
        }

        val clean = validate(draft)
        if (host.collegeId.isBlank()) {
            throw AppException("Finish your profile before hosting an event.")
        }

        try {
            val collegeName = colleges.document(host.collegeId)
                .get()
                .awaitResult()
                .getString("name")
                .orEmpty()
                .ifBlank { host.collegeId }

            val reference = events.document()
            reference.set(
                mapOf(
                    "collegeId" to host.collegeId,
                    "collegeName" to collegeName,
                    "hostId" to uid,
                    "hostName" to host.name,
                    "title" to clean.title,
                    "description" to clean.description,
                    "category" to clean.category.wireValue,
                    "bannerUrl" to clean.bannerUrl,
                    "venue" to clean.venue,
                    "startsAt" to Timestamp(Date(clean.startsAt)),
                    "endsAt" to Timestamp(Date(clean.endsAt)),
                    "capacity" to clean.capacity,
                    "registrationOpen" to true,
                    "visibility" to clean.visibility.wireValue,
                    "registeredCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()

            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't create your event. Please try again.")
        }
    }

    override suspend fun updateEvent(eventId: String, draft: EventDraft) {
        requireUid()
        val clean = validate(draft)

        try {
            events.document(eventId)
                .update(
                    mapOf(
                        "title" to clean.title,
                        "description" to clean.description,
                        "category" to clean.category.wireValue,
                        "bannerUrl" to clean.bannerUrl,
                        "venue" to clean.venue,
                        "startsAt" to Timestamp(Date(clean.startsAt)),
                        "endsAt" to Timestamp(Date(clean.endsAt)),
                        "capacity" to clean.capacity
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save your changes. Please try again.")
        }
    }

    override suspend fun setRegistrationOpen(eventId: String, open: Boolean) {
        requireUid()

        try {
            events.document(eventId)
                .update("registrationOpen", open)
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't change registration.")
        }
    }

    override suspend fun deleteEvent(eventId: String) {
        requireUid()

        try {
            events.document(eventId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this event.")
        }
    }

    override suspend fun register(eventId: String, student: UserProfile) {
        val uid = requireUid()
        if (student.uid != uid) {
            throw AppException("Your profile doesn't match this account. Please log in again.")
        }

        val eventReference = events.document(eventId)
        val registrationReference = eventReference.collection(REGISTRATIONS).document(uid)

        try {
            firestore.runTransaction { transaction ->
                val event = transaction.get(eventReference).takeIf { it.exists() }?.toEvent()
                    ?: throw AppException("This event is no longer available.")
                val existing = transaction.get(registrationReference)
                // Retrying a successful registration is harmless, even after a lost response.
                if (!existing.exists()) {
                    if (event.collegeId != student.collegeId &&
                        event.visibility != EventVisibility.Public
                    ) throw AppException("This event is only open to students of its college.")
                    if (!event.registrationOpen || event.hasEnded()) {
                        throw AppException("Registration is closed for this event.")
                    }
                    if (event.isFull) throw AppException("This event is full.")
                    transaction.set(
                        registrationReference,
                        mapOf(
                            "uid" to uid,
                            "name" to student.name,
                            "username" to student.username,
                            "collegeId" to student.collegeId,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "checkedIn" to false,
                            "checkInCode" to newCheckInCode()
                        )
                    )
                    transaction.update(eventReference, "registeredCount", event.registeredCount + 1)
                }
            }.awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException(
                "We couldn't register you. The event may be full or closed now."
            )
        }
    }

    override suspend fun unregister(eventId: String) {
        val uid = requireUid()
        val eventReference = events.document(eventId)
        val registrationReference = eventReference.collection(REGISTRATIONS).document(uid)

        try {
            firestore.runTransaction { transaction ->
                val event = transaction.get(eventReference).takeIf { it.exists() }?.toEvent()
                    ?: throw AppException("This event is no longer available.")
                val registration = transaction.get(registrationReference)
                if (registration.exists()) {
                    transaction.delete(registrationReference)
                    transaction.update(eventReference, "registeredCount", (event.registeredCount - 1).coerceAtLeast(0))
                }
            }.awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't cancel your registration.")
        }
    }

    override fun observeMyRegistration(eventId: String): Flow<Boolean> = callbackFlow {
        val registration = events.document(eventId)
            .collection(REGISTRATIONS)
            .document(requireUid())
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error.toFirestoreException("We couldn't load your registration."))
                    return@addSnapshotListener
                }

                trySend(snapshot?.exists() == true)
            }

        awaitClose { registration.remove() }
    }

    override suspend fun getMyRegistration(eventId: String): EventRegistration? =
        getRegistration(eventId, requireUid())

    override suspend fun getRegistration(eventId: String, uid: String): EventRegistration? {
        if (eventId.isBlank() || uid.isBlank()) return null

        return try {
            events.document(eventId)
                .collection(REGISTRATIONS)
                .document(uid)
                .get()
                .awaitResult()
                .takeIf { it.exists() }
                ?.toRegistration()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this registration.")
        }
    }

    override suspend fun setCheckedIn(eventId: String, uid: String, checkedIn: Boolean) {
        val hostUid = requireUid()

        try {
            // Rules allow only the event host, and only these three fields. Undo
            // clears the timestamp and the host stamp instead of deleting them.
            events.document(eventId)
                .collection(REGISTRATIONS)
                .document(uid)
                .update(
                    mapOf(
                        "checkedIn" to checkedIn,
                        "checkedInAt" to if (checkedIn) {
                            FieldValue.serverTimestamp()
                        } else {
                            null
                        },
                        "checkedInBy" to if (checkedIn) hostUid else ""
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update this check-in.")
        }
    }

    override fun observeRegistrations(eventId: String): Flow<List<EventRegistration>> =
        callbackFlow {
            val registration = events.document(eventId)
                .collection(REGISTRATIONS)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(REGISTRATION_LIMIT.toLong())
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error.toFirestoreException("We couldn't load the registered students."))
                        return@addSnapshotListener
                    }

                    trySend(snapshot?.documents?.mapNotNull { it.toRegistration() }.orEmpty())
                }

            awaitClose { registration.remove() }
        }

    override suspend fun getMyEvents(): List<CampusEvent> {
        val uid = requireUid()

        try {
            // One collection-group query finds this student's registrations, then
            // one `whereIn` loads their events instead of a read per event.
            val registrations = firestore.collectionGroup(REGISTRATIONS)
                .whereEqualTo("uid", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_EVENTS_LIMIT.toLong())
                .get()
                .awaitResult()

            val eventIds = registrations.documents
                .mapNotNull { it.reference.parent.parent?.id }
                .distinct()

            if (eventIds.isEmpty()) return emptyList()

            val snapshot = events
                .whereIn(FieldPath.documentId(), eventIds)
                .get()
                .awaitResult()

            val now = System.currentTimeMillis()
            return snapshot.documents
                .mapNotNull { it.toEvent() }
                .filter { it.startsAt > now }
                .sortedBy { it.startsAt }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your registered events.")
        }
    }

    override suspend fun getHostedEvents(): List<CampusEvent> {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            // Filtering by collegeId keeps the query inside the read rule and
            // needs only single-field indexes; sorting is done in memory.
            val snapshot = events
                .whereEqualTo("hostId", uid)
                .whereEqualTo("collegeId", collegeId)
                .limit(HOSTED_EVENTS_LIMIT.toLong())
                .get()
                .awaitResult()

            return snapshot.documents
                .mapNotNull { it.toEvent() }
                .sortedByDescending { it.startsAt }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your hosted events.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private suspend fun collegeIdOf(uid: String): String {
        cachedCollege?.let { (cachedUid, collegeId) ->
            if (cachedUid == uid) return collegeId
        }

        val snapshot = try {
            users.document(uid).get().awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your college.")
        }

        val collegeId = snapshot.getString("collegeId").orEmpty()
        if (collegeId.isBlank()) {
            throw AppException("Finish your profile before opening events.")
        }

        cachedCollege = uid to collegeId
        return collegeId
    }

    private fun validate(draft: EventDraft): EventDraft {
        val title = draft.title.trim()
        if (title.isBlank()) throw AppException("Give your event a title.")
        if (title.length > MAX_TITLE_LENGTH) {
            throw AppException("Titles can be up to $MAX_TITLE_LENGTH characters.")
        }

        val description = draft.description.trim()
        if (description.length > MAX_DESCRIPTION_LENGTH) {
            throw AppException("Descriptions can be up to $MAX_DESCRIPTION_LENGTH characters.")
        }

        val bannerUrl = draft.bannerUrl.trim()
        if (bannerUrl.length > MAX_LINK_LENGTH && !isCampusImage(bannerUrl)) {
            throw AppException("Banner links can be up to $MAX_LINK_LENGTH characters.")
        }
        if (bannerUrl.isNotEmpty() && !isCampusImage(bannerUrl)) {
            throw AppException("Choose a banner photo or enter a valid HTTPS image link.")
        }

        val venue = draft.venue.trim()
        if (venue.isBlank()) throw AppException("Add a venue.")
        if (venue.length > MAX_VENUE_LENGTH) {
            throw AppException("Venues can be up to $MAX_VENUE_LENGTH characters.")
        }

        if (draft.startsAt <= 0L) throw AppException("Pick a start date and time.")
        if (draft.endsAt <= draft.startsAt) {
            throw AppException("The end time must be after the start time.")
        }
        if (draft.capacity < 0L) throw AppException("Capacity cannot be negative.")

        return draft.copy(
            title = title,
            description = description,
            bannerUrl = bannerUrl,
            venue = venue
        )
    }

    private fun DocumentSnapshot.toEvent(): CampusEvent? {
        if (!exists()) return null

        return CampusEvent(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            collegeName = getString("collegeName").orEmpty(),
            hostId = getString("hostId").orEmpty(),
            hostName = getString("hostName").orEmpty(),
            title = getString("title").orEmpty(),
            description = getString("description").orEmpty(),
            category = EventCategory.fromWire(getString("category")),
            bannerUrl = getString("bannerUrl").orEmpty(),
            venue = getString("venue").orEmpty(),
            startsAt = getTimestamp("startsAt")?.toDate()?.time ?: 0L,
            endsAt = getTimestamp("endsAt")?.toDate()?.time ?: 0L,
            capacity = getLong("capacity") ?: 0L,
            registrationOpen = getBoolean("registrationOpen") ?: false,
            visibility = EventVisibility.fromWire(getString("visibility")),
            registeredCount = getLong("registeredCount") ?: 0L,
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private fun DocumentSnapshot.toRegistration(): EventRegistration? {
        if (!exists()) return null

        return EventRegistration(
            uid = getString("uid").orEmpty().ifBlank { id },
            name = getString("name").orEmpty(),
            username = getString("username").orEmpty(),
            collegeId = getString("collegeId").orEmpty(),
            createdAt = getTimestamp("createdAt")?.toDate()?.time,
            checkedIn = getBoolean("checkedIn") ?: false,
            checkInCode = getString("checkInCode").orEmpty(),
            checkedInAt = getTimestamp("checkedInAt")?.toDate()?.time,
            checkedInBy = getString("checkedInBy").orEmpty()
        )
    }

    /** 12 characters, uppercase letters and digits, so it is easy to compare. */
    private fun newCheckInCode(): String = buildString {
        repeat(CHECK_IN_CODE_LENGTH) {
            append(CHECK_IN_ALPHABET[secureRandom.nextInt(CHECK_IN_ALPHABET.length)])
        }
    }

    private companion object {
        const val EVENTS = "events"
        const val REGISTRATIONS = "registrations"
        const val USERS = "users"
        const val COLLEGES = "colleges"
        const val REGISTRATION_LIMIT = 200
        const val CHECK_IN_CODE_LENGTH = 12
        const val CHECK_IN_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val secureRandom = java.security.SecureRandom()
        const val MY_EVENTS_LIMIT = 10
        const val HOSTED_EVENTS_LIMIT = 50
        const val MAX_TITLE_LENGTH = 100
        const val MAX_DESCRIPTION_LENGTH = 2000
        const val MAX_VENUE_LENGTH = 200
        const val MAX_LINK_LENGTH = 500
    }
}
