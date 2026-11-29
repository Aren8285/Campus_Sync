package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.ExamType
import com.campussync.app.data.model.ResourceDraft
import com.campussync.app.data.model.ResourceLinkKind
import com.campussync.app.data.model.ResourceType
import com.campussync.app.data.model.StudyResource
import com.campussync.app.core.karma.KarmaReason
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.ResourceCursor
import com.campussync.app.domain.repository.ResourceFilter
import com.campussync.app.domain.repository.ResourcePage
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.ResourceSort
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

@Singleton
class FirestoreResourceRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val karmaAwarder: KarmaAwarder
) : ResourceRepository {

    private val resources = firestore.collection(RESOURCES)
    private val users = firestore.collection(USERS)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getResources(
        type: ResourceType,
        filter: ResourceFilter?,
        sort: ResourceSort,
        search: String,
        cursor: ResourceCursor?,
        pageSize: Int
    ): ResourcePage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val trimmedSearch = search.trim().take(MAX_TITLE)

        try {
            val page = if (trimmedSearch.isNotEmpty()) {
                // A title prefix is a range on `title`, so Firestore orders by
                // title and the sort/filter chips are hidden while searching.
                var query = resources
                    .whereEqualTo("collegeId", collegeId)
                    .whereEqualTo("type", type.wireValue)
                    .whereGreaterThanOrEqualTo("title", trimmedSearch)
                    .whereLessThanOrEqualTo("title", trimmedSearch + TITLE_PREFIX_END)
                    .orderBy("title", Query.Direction.ASCENDING)

                cursor?.title?.let { query = query.startAfter(it) }
                query.limit(pageSize.toLong()).get().awaitResult()
            } else {
                var query: Query = resources
                    .whereEqualTo("collegeId", collegeId)
                    .whereEqualTo("type", type.wireValue)

                // Only one filter at a time keeps the index list short.
                query = when (filter) {
                    is ResourceFilter.Semester ->
                        query.whereEqualTo("semester", filter.value.toLong())

                    is ResourceFilter.Subject -> query.whereEqualTo("subject", filter.value)
                    is ResourceFilter.ExamYear ->
                        query.whereEqualTo("examYear", filter.value.toLong())

                    is ResourceFilter.ExamTypeFilter ->
                        query.whereEqualTo("examType", filter.value.wireValue)

                    null -> query
                }

                query = when (sort) {
                    ResourceSort.New -> query.orderBy("createdAt", Query.Direction.DESCENDING)
                    ResourceSort.Top -> query
                        .orderBy("score", Query.Direction.DESCENDING)
                        .orderBy("createdAt", Query.Direction.DESCENDING)
                }

                if (cursor != null) {
                    query = when (sort) {
                        ResourceSort.New ->
                            query.startAfter(Timestamp(Date(cursor.createdAt)))

                        ResourceSort.Top -> query.startAfter(
                            cursor.score,
                            Timestamp(Date(cursor.createdAt))
                        )
                    }
                }

                query.limit(pageSize.toLong()).get().awaitResult()
            }

            val mapped = page.documents.mapNotNull { it.toResource() }
            val last = mapped.lastOrNull()
            val nextCursor = if (mapped.size >= pageSize && last != null) {
                ResourceCursor(
                    title = last.title,
                    score = last.score,
                    createdAt = last.createdAt ?: 0L
                )
            } else {
                null
            }

            return ResourcePage(resources = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load these resources.")
        }
    }

    override suspend fun getResource(resourceId: String): StudyResource? {
        if (resourceId.isBlank()) return null

        return try {
            resources.document(resourceId)
                .get()
                .awaitResult()
                .takeIf { it.exists() }
                ?.toResource()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this resource.")
        }
    }

    override suspend fun createResource(author: UserProfile, draft: ResourceDraft): String {
        val uid = requireUid()
        if (author.uid != uid) {
            throw AppException("Your profile doesn't match this account. Please log in again.")
        }

        val clean = validate(draft)
        val reference = resources.document()

        val data = mutableMapOf<String, Any>(
            "collegeId" to author.collegeId,
            "type" to clean.type.wireValue,
            "title" to clean.title,
            "description" to clean.description,
            "subject" to clean.subject,
            "department" to clean.department,
            "semester" to clean.semester.toLong(),
            "linkUrl" to clean.linkUrl,
            "linkKind" to clean.linkKind.wireValue,
            "tags" to clean.tags,
            "authorId" to uid,
            "authorName" to author.name,
            "upvotedBy" to emptyList<String>(),
            "score" to 0L,
            "ratingSum" to 0L,
            "ratingCount" to 0L,
            "bookmarkCount" to 0L,
            "reportCount" to 0L,
            "createdAt" to FieldValue.serverTimestamp()
        )

        // Rules reject these two fields on anything that is not a PYQ.
        if (clean.type == ResourceType.Pyq) {
            data["examYear"] = (clean.examYear ?: 0).toLong()
            data["examType"] = (clean.examType ?: ExamType.Other).wireValue
        }

        try {
            reference.set(data).awaitResult()
            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't upload this resource. Please try again.")
        }
    }

    override suspend fun deleteResource(resourceId: String) {
        requireUid()

        try {
            resources.document(resourceId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this resource.")
        }
    }

    override suspend fun setUpvoted(resourceId: String, upvoted: Boolean) {
        val uid = requireUid()

        try {
            firestore.runTransaction { transaction ->
                val reference = resources.document(resourceId)
                val snapshot = transaction.get(reference)
                if (!snapshot.exists()) {
                    throw AppException("This resource is no longer available.")
                }

                val current = (snapshot.get("upvotedBy") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                val next = if (upvoted) {
                    if (uid in current) current else current + uid
                } else {
                    current - uid
                }

                // Only a new upvote pays karma; un-upvoting never takes it back.
                if (upvoted && uid !in current) {
                    karmaAwarder.award(
                        transaction = transaction,
                        receiverId = snapshot.getString("authorId").orEmpty(),
                        collegeId = snapshot.getString("collegeId").orEmpty(),
                        reason = KarmaReason.ResourceUpvote,
                        refType = "resource",
                        refId = resourceId
                    )
                }

                transaction.update(
                    reference,
                    mapOf(
                        "upvotedBy" to next,
                        "score" to next.size.toLong()
                    )
                )
                Unit
            }.awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save your upvote.")
        }
    }

    override suspend fun setRating(resourceId: String, value: Int) {
        val uid = requireUid()
        if (value !in MIN_RATING..MAX_RATING) {
            throw AppException("Ratings go from 1 to 5 stars.")
        }

        try {
            firestore.runTransaction { transaction ->
                val resourceReference = resources.document(resourceId)
                val ratingReference = resourceReference.collection(RATINGS).document(uid)
                val resourceSnapshot = transaction.get(resourceReference)
                val ratingSnapshot = transaction.get(ratingReference)

                if (!resourceSnapshot.exists()) {
                    throw AppException("This resource is no longer available.")
                }

                val previous = ratingSnapshot.getLong("value")?.toInt() ?: 0
                val sum = resourceSnapshot.getLong("ratingSum") ?: 0L
                val count = resourceSnapshot.getLong("ratingCount") ?: 0L
                val isFirstRating = !ratingSnapshot.exists()

                // A new rating adds its value and one count; a changed rating adds
                // only the difference, so the count stays the same.
                val newSum = sum - previous + value
                val newCount = if (isFirstRating) count + 1 else count

                transaction.set(
                    ratingReference,
                    mapOf(
                        "value" to value.toLong(),
                        "createdAt" to (
                            ratingSnapshot.getTimestamp("createdAt")
                                ?: FieldValue.serverTimestamp()
                            )
                    )
                )
                transaction.update(
                    resourceReference,
                    mapOf(
                        "ratingSum" to newSum,
                        "ratingCount" to newCount
                    )
                )
                Unit
            }.awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save your rating.")
        }
    }

    override suspend fun getMyRating(resourceId: String): Int? {
        val uid = requireUid()

        return try {
            resources.document(resourceId)
                .collection(RATINGS)
                .document(uid)
                .get()
                .awaitResult()
                .getLong("value")
                ?.toInt()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            null
        }
    }

    override suspend fun setBookmarked(resource: StudyResource, bookmarked: Boolean) {
        val uid = requireUid()
        val resourceReference = resources.document(resource.id)
        val bookmarkReference = users.document(uid).collection(BOOKMARKS).document(resource.id)

        try {
            val batch = firestore.batch()

            if (bookmarked) {
                batch.set(
                    bookmarkReference,
                    mapOf(
                        "resourceId" to resource.id,
                        "type" to resource.type.wireValue,
                        "title" to resource.title,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(resourceReference, "bookmarkCount", FieldValue.increment(1))
            } else {
                batch.delete(bookmarkReference)
                batch.update(resourceReference, "bookmarkCount", FieldValue.increment(-1))
            }

            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update your bookmarks.")
        }
    }

    override suspend fun isBookmarked(resourceId: String): Boolean {
        val uid = requireUid()

        return try {
            users.document(uid)
                .collection(BOOKMARKS)
                .document(resourceId)
                .get()
                .awaitResult()
                .exists()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            false
        }
    }

    override suspend fun getMyResources(): List<StudyResource> {
        val uid = requireUid()

        try {
            return resources
                .whereEqualTo("authorId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toResource() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your uploads.")
        }
    }

    override suspend fun getBookmarkedResources(): List<StudyResource> {
        val uid = requireUid()

        try {
            val bookmarks = users.document(uid)
                .collection(BOOKMARKS)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents

            val ids = bookmarks.map { it.id }.distinct()
            if (ids.isEmpty()) return emptyList()

            // One `whereIn` instead of a read per bookmark, and the saved order is
            // restored from the bookmark list afterwards.
            val ordered = ids.withIndex().associate { (index, id) -> id to index }
            return resources
                .whereIn(FieldPath.documentId(), ids)
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toResource() }
                .sortedBy { ordered[it.id] ?: Int.MAX_VALUE }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your bookmarks.")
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
            throw AppException("Finish your profile before opening Learn.")
        }

        cachedCollege = uid to collegeId
        return collegeId
    }

    private fun validate(draft: ResourceDraft): ResourceDraft {
        val title = draft.title.trim()
        if (title.isBlank()) throw AppException("Give this resource a title.")
        if (title.length > MAX_TITLE) {
            throw AppException("Titles can be up to $MAX_TITLE characters.")
        }

        val description = draft.description.trim()
        if (description.length > MAX_DESCRIPTION) {
            throw AppException("Descriptions can be up to $MAX_DESCRIPTION characters.")
        }

        val subject = draft.subject.trim()
        if (subject.isBlank()) throw AppException("Add the subject.")
        if (subject.length > MAX_SUBJECT) {
            throw AppException("Subjects can be up to $MAX_SUBJECT characters.")
        }

        val department = draft.department.trim()
        if (department.length > MAX_DEPARTMENT) {
            throw AppException("Departments can be up to $MAX_DEPARTMENT characters.")
        }

        if (draft.semester !in ResourceRepository.SEMESTERS) {
            throw AppException("Pick a semester from 1 to 8.")
        }

        val linkUrl = draft.linkUrl.trim()
        if (!linkUrl.startsWith("https://")) {
            throw AppException("Paste a public https:// link.")
        }
        if (linkUrl.length > MAX_LINK) {
            throw AppException("Links can be up to $MAX_LINK characters.")
        }

        val tags = draft.tags
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TAGS)
        if (tags.any { it.length > MAX_TAG }) {
            throw AppException("Tags can be up to $MAX_TAG characters.")
        }

        if (draft.type == ResourceType.Pyq) {
            val year = draft.examYear ?: 0
            if (year !in MIN_EXAM_YEAR..MAX_EXAM_YEAR) {
                throw AppException("Enter the exam year, for example 2024.")
            }
            if (draft.examType == null) throw AppException("Pick the exam type.")
        }

        return draft.copy(
            title = title,
            description = description,
            subject = subject,
            department = department,
            linkUrl = linkUrl,
            tags = tags,
            examYear = if (draft.type == ResourceType.Pyq) draft.examYear else null,
            examType = if (draft.type == ResourceType.Pyq) draft.examType else null
        )
    }

    private fun DocumentSnapshot.toResource(): StudyResource? {
        if (!exists()) return null

        return StudyResource(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            type = ResourceType.fromWire(getString("type")),
            title = getString("title").orEmpty(),
            description = getString("description").orEmpty(),
            subject = getString("subject").orEmpty(),
            department = getString("department").orEmpty(),
            semester = (getLong("semester") ?: 1L).toInt(),
            linkUrl = getString("linkUrl").orEmpty(),
            linkKind = ResourceLinkKind.fromWire(getString("linkKind")),
            tags = (get("tags") as? List<*>)?.filterIsInstance<String>().orEmpty(),
            authorId = getString("authorId").orEmpty(),
            authorName = getString("authorName").orEmpty(),
            upvotedBy = (get("upvotedBy") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            score = getLong("score") ?: 0L,
            ratingSum = getLong("ratingSum") ?: 0L,
            ratingCount = getLong("ratingCount") ?: 0L,
            bookmarkCount = getLong("bookmarkCount") ?: 0L,
            reportCount = getLong("reportCount") ?: 0L,
            examYear = getLong("examYear")?.toInt(),
            examType = ExamType.fromWire(getString("examType")),
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private companion object {
        const val RESOURCES = "resources"
        const val RATINGS = "ratings"
        const val BOOKMARKS = "bookmarks"
        const val USERS = "users"
        const val MY_LIST_LIMIT = 20
        const val MIN_RATING = 1
        const val MAX_RATING = 5
        const val MIN_EXAM_YEAR = 1990
        const val MAX_EXAM_YEAR = 2100
        const val MAX_TAG = 20
        const val MAX_TITLE = 100
        const val MAX_DESCRIPTION = 500
        const val MAX_SUBJECT = 60
        const val MAX_DEPARTMENT = 60
        const val MAX_LINK = 500
        const val MAX_TAGS = 5

        // End of the title-prefix range: the last printable private-use character.
        const val TITLE_PREFIX_END = "\uF8FF"
    }
}
