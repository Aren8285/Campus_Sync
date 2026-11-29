package com.campussync.app.data.repository

import com.campussync.app.core.karma.KarmaReason
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.MyPartnerRequest
import com.campussync.app.data.model.PartnerDraft
import com.campussync.app.data.model.PartnerKind
import com.campussync.app.data.model.PartnerPost
import com.campussync.app.data.model.PartnerPostStatus
import com.campussync.app.data.model.PartnerRequest
import com.campussync.app.data.model.PartnerRequestStatus
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.PartnerCursor
import com.campussync.app.domain.repository.PartnerPage
import com.campussync.app.domain.repository.PartnerRepository
import com.campussync.app.domain.repository.StudentCursor
import com.campussync.app.domain.repository.StudentPage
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
class FirestorePartnerRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val karmaAwarder: KarmaAwarder
) : PartnerRepository {

    private val posts = firestore.collection(PARTNER_POSTS)
    private val users = firestore.collection(USERS)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getPosts(
        kind: PartnerKind,
        subject: String?,
        cursor: PartnerCursor?,
        pageSize: Int
    ): PartnerPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            var query: Query = posts
                .whereEqualTo("collegeId", collegeId)
                .whereEqualTo("kind", kind.wireValue)

            subject?.takeIf { it.isNotBlank() }?.let {
                query = query.whereEqualTo("subject", it)
            }

            query = query.orderBy("createdAt", Query.Direction.DESCENDING)
            cursor?.let { query = query.startAfter(Timestamp(Date(it.createdAt))) }

            val page = query.limit(pageSize.toLong()).get().awaitResult()
            val mapped = page.documents.mapNotNull { it.toPartnerPost() }
            val last = mapped.lastOrNull()
            val nextCursor = if (mapped.size >= pageSize && last != null) {
                PartnerCursor(createdAt = last.createdAt ?: 0L)
            } else {
                null
            }

            return PartnerPage(posts = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load partner posts.")
        }
    }

    override suspend fun getPost(postId: String): PartnerPost? {
        requireUid()

        return try {
            posts.document(postId).get().awaitResult().toPartnerPost()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this post.")
        }
    }

    override suspend fun createPost(author: UserProfile, draft: PartnerDraft): String {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val clean = validate(draft)

        val reference = posts.document()
        val data = mutableMapOf<String, Any>(
            "collegeId" to collegeId,
            "authorId" to uid,
            "authorName" to author.name,
            "authorUsername" to author.username,
            "kind" to clean.kind.wireValue,
            "title" to clean.title,
            "description" to clean.description,
            "subject" to clean.subject,
            "skillsNeeded" to clean.skillsNeeded,
            "availability" to clean.availability,
            "status" to PartnerPostStatus.Open.wireValue,
            "requestCount" to 0L,
            "createdAt" to FieldValue.serverTimestamp()
        )
        // Study posts have no team size at all; rules reject the field for them.
        clean.teamSizeValue()?.let { data["teamSize"] = it.toLong() }

        try {
            reference.set(data).awaitResult()
            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't post this request.")
        }
    }

    override suspend fun setStatus(postId: String, open: Boolean) {
        requireUid()

        try {
            posts.document(postId).update(
                "status",
                if (open) PartnerPostStatus.Open.wireValue else PartnerPostStatus.Closed.wireValue
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update this post.")
        }
    }

    override suspend fun deletePost(postId: String) {
        requireUid()

        try {
            posts.document(postId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this post.")
        }
    }

    override suspend fun getMyPosts(): List<PartnerPost> {
        val uid = requireUid()

        try {
            return posts
                .whereEqualTo("authorId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toPartnerPost() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your posts.")
        }
    }

    override suspend fun getRequests(postId: String): List<PartnerRequest> {
        requireUid()

        try {
            return posts.document(postId)
                .collection(REQUESTS)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(REQUEST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toPartnerRequest() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the requests.")
        }
    }

    override suspend fun getMyRequest(postId: String): PartnerRequest? {
        val uid = requireUid()

        return try {
            val snapshot = posts.document(postId)
                .collection(REQUESTS)
                .document(uid)
                .get()
                .awaitResult()
            snapshot.toPartnerRequest()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your request.")
        }
    }

    override suspend fun requestToJoin(post: PartnerPost, profile: UserProfile, message: String) {
        val uid = requireUid()
        collegeIdOf(uid)

        if (post.status != PartnerPostStatus.Open) {
            throw AppException("This post is closed.")
        }
        if (post.authorId == uid) {
            throw AppException("You can't request your own post.")
        }

        val trimmed = message.trim()
        if (trimmed.length > MAX_MESSAGE) {
            throw AppException("Messages can be up to $MAX_MESSAGE characters.")
        }

        val requestReference = posts.document(post.id)
            .collection(REQUESTS)
            .document(uid)

        try {
            if (requestReference.get().awaitResult().exists()) {
                throw AppException("You already asked to join this.")
            }

            val batch = firestore.batch()
            batch.set(
                requestReference,
                mapOf(
                    "uid" to uid,
                    "name" to profile.name,
                    "username" to profile.username,
                    "message" to trimmed,
                    "status" to PartnerRequestStatus.Pending.wireValue,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(posts.document(post.id), "requestCount", FieldValue.increment(1))
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't send your request.")
        }
    }

    override suspend fun respond(postId: String, requesterId: String, accept: Boolean) {
        requireUid()

        try {
            val post = posts.document(postId).get().awaitResult()
            if (!post.exists()) throw AppException("This post is no longer available.")

            val requestReference = posts.document(postId)
                .collection(REQUESTS)
                .document(requesterId)
            if (!requestReference.get().awaitResult().exists()) {
                throw AppException("This request is no longer available.")
            }

            val batch = firestore.batch()
            batch.update(
                requestReference,
                "status",
                if (accept) {
                    PartnerRequestStatus.Accepted.wireValue
                } else {
                    PartnerRequestStatus.Declined.wireValue
                }
            )

            // An accepted partner earns karma; the ledger ID keeps it once per post.
            if (accept) {
                karmaAwarder.award(
                    batch = batch,
                    receiverId = requesterId,
                    collegeId = post.getString("collegeId").orEmpty(),
                    reason = KarmaReason.PartnerAccepted,
                    refType = "partner_post",
                    refId = postId
                )
            }

            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't update this request.")
        }
    }

    override suspend fun withdraw(postId: String) {
        val uid = requireUid()

        try {
            posts.document(postId)
                .collection(REQUESTS)
                .document(uid)
                .delete()
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't withdraw your request.")
        }
    }

    override suspend fun getMyRequests(): List<MyPartnerRequest> {
        val uid = requireUid()

        try {
            val requestDocs = firestore.collectionGroup(REQUESTS)
                .whereEqualTo("uid", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents

            val postIds = requestDocs
                .mapNotNull { it.reference.parent.parent?.id }
                .distinct()
            val postSnapshots = if (postIds.isEmpty()) {
                emptyList()
            } else {
                // One query for every post instead of a read per request.
                posts.whereIn(FieldPath.documentId(), postIds)
                    .get()
                    .awaitResult()
                    .documents
            }
            val postsById = postSnapshots.associateBy { it.id }

            return requestDocs.map { document ->
                val postId = document.reference.parent.parent?.id.orEmpty()
                MyPartnerRequest(
                    request = document.toPartnerRequest()
                        ?: PartnerRequest(uid = uid),
                    post = postsById[postId]?.toPartnerPost()
                )
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your requests.")
        }
    }

    override suspend fun discoverStudents(
        skill: String,
        cursor: StudentCursor?,
        pageSize: Int
    ): StudentPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val normalized = skill.trim().lowercase()

        if (normalized.isBlank()) return StudentPage(emptyList(), null)

        try {
            var query: Query = users
                .whereEqualTo("collegeId", collegeId)
                .whereArrayContains("skills", normalized)
                .orderBy("name", Query.Direction.ASCENDING)

            cursor?.let { query = query.startAfter(it.name) }

            val page = query.limit(pageSize.toLong()).get().awaitResult()
            val mapped = page.documents.mapNotNull { it.toUserProfile() }
            val last = mapped.lastOrNull()
            val nextCursor = if (mapped.size >= pageSize && last != null) {
                StudentCursor(name = last.name)
            } else {
                null
            }

            return StudentPage(students = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't search students by skill.")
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
            throw AppException("Finish your profile before opening Collab.")
        }

        cachedCollege = uid to collegeId
        return collegeId
    }

    private fun validate(draft: PartnerDraft): PartnerDraft {
        val title = draft.title.trim()
        if (title.isBlank()) throw AppException("Give your request a title.")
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

        val skills = draft.skillsNeeded
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (skills.size > MAX_SKILLS) {
            throw AppException("List at most $MAX_SKILLS skills.")
        }
        if (skills.any { it.length > MAX_SKILL_LENGTH }) {
            throw AppException("Skills can be up to $MAX_SKILL_LENGTH characters.")
        }

        val availability = draft.availability.trim()
        if (availability.length > MAX_AVAILABILITY) {
            throw AppException("Availability can be up to $MAX_AVAILABILITY characters.")
        }

        if (draft.kind == PartnerKind.Project) {
            draft.teamSizeValue()
                ?: throw AppException("Team size must be between $MIN_TEAM_SIZE and $MAX_TEAM_SIZE.")
        }

        return draft.copy(
            title = title,
            description = description,
            subject = subject,
            skillsNeeded = skills,
            availability = availability
        )
    }

    private fun PartnerDraft.teamSizeValue(): Int? {
        if (kind != PartnerKind.Project) return null
        val value = teamSize.trim().toIntOrNull() ?: return null
        return value.takeIf { it in MIN_TEAM_SIZE..MAX_TEAM_SIZE }
    }

    private fun DocumentSnapshot.toPartnerPost(): PartnerPost? {
        if (!exists()) return null

        return PartnerPost(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            authorId = getString("authorId").orEmpty(),
            authorName = getString("authorName").orEmpty(),
            authorUsername = getString("authorUsername").orEmpty(),
            kind = PartnerKind.fromWire(getString("kind")),
            title = getString("title").orEmpty(),
            description = getString("description").orEmpty(),
            subject = getString("subject").orEmpty(),
            skillsNeeded = (get("skillsNeeded") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            availability = getString("availability").orEmpty(),
            teamSize = getLong("teamSize")?.toInt(),
            status = PartnerPostStatus.fromWire(getString("status")),
            requestCount = getLong("requestCount") ?: 0L,
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private fun DocumentSnapshot.toPartnerRequest(): PartnerRequest? {
        if (!exists()) return null

        return PartnerRequest(
            uid = getString("uid") ?: id,
            name = getString("name").orEmpty(),
            username = getString("username").orEmpty(),
            message = getString("message").orEmpty(),
            status = PartnerRequestStatus.fromWire(getString("status")),
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private companion object {
        const val PARTNER_POSTS = "partnerPosts"
        const val REQUESTS = "requests"
        const val USERS = "users"
        const val MY_LIST_LIMIT = PartnerRepository.MY_LIST_LIMIT
        const val REQUEST_LIMIT = PartnerRepository.REQUEST_LIMIT
        const val MAX_TITLE = PartnerRepository.MAX_TITLE
        const val MAX_DESCRIPTION = PartnerRepository.MAX_DESCRIPTION
        const val MAX_SUBJECT = PartnerRepository.MAX_SUBJECT
        const val MAX_SKILLS = PartnerRepository.MAX_SKILLS
        const val MAX_SKILL_LENGTH = PartnerRepository.MAX_SKILL_LENGTH
        const val MAX_AVAILABILITY = PartnerRepository.MAX_AVAILABILITY
        const val MAX_MESSAGE = PartnerRepository.MAX_MESSAGE
        const val MIN_TEAM_SIZE = PartnerRepository.MIN_TEAM_SIZE
        const val MAX_TEAM_SIZE = PartnerRepository.MAX_TEAM_SIZE
    }
}
