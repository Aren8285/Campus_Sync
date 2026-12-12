package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.CareerComment
import com.campussync.app.data.model.CareerKind
import com.campussync.app.data.model.CareerPost
import com.campussync.app.domain.repository.CareerCursor
import com.campussync.app.domain.repository.CareerPage
import com.campussync.app.domain.repository.CareerRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreCareerRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val safetyRepository: SafetyRepository
) : CareerRepository {

    private val posts = firestore.collection(CAREER_POSTS)
    private val users = firestore.collection(USERS)

    override suspend fun getPosts(cursor: CareerCursor?): CareerPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)
        val blocked = blockedUids()

        try {
            var query: Query = posts
                .whereEqualTo("collegeId", collegeId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(CareerRepository.PAGE_SIZE.toLong())

            cursor?.let { query = query.startAfter(Timestamp(Date(it.createdAt))) }

            val snapshot = query.get().awaitResult()
            val page = snapshot.documents
                .map { it.toCareerPost() }
                .filter { it.authorId !in blocked }
            val last = snapshot.documents.lastOrNull()
                ?.getTimestamp("createdAt")
                ?.toDate()
                ?.time
            val next = if (snapshot.documents.size == CareerRepository.PAGE_SIZE && last != null) {
                CareerCursor(last)
            } else {
                null
            }

            return CareerPage(page, next)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't load career posts.")
        }
    }

    override suspend fun getPost(postId: String): CareerPost? {
        requireUid()
        if (postId.isBlank()) return null

        return try {
            val snapshot = posts.document(postId).get().awaitResult()
            if (snapshot.exists()) snapshot.toCareerPost() else null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this post.")
        }
    }

    override suspend fun create(title: String, body: String, kind: CareerKind) {
        val uid = requireUid()
        val cleanTitle = title.trim()
        val cleanBody = body.trim()

        if (cleanTitle.isEmpty()) throw AppException("Add a title.")
        if (cleanTitle.length > CareerRepository.MAX_TITLE) {
            throw AppException("Titles can be up to ${CareerRepository.MAX_TITLE} characters.")
        }
        if (cleanBody.isEmpty()) throw AppException("Write the post.")
        if (cleanBody.length > CareerRepository.MAX_BODY) {
            throw AppException("Posts can be up to ${CareerRepository.MAX_BODY} characters.")
        }

        try {
            val profile = users.document(uid).get().awaitResult()
            if (profile.getString("role") != ROLE_ALUMNI) {
                throw AppException("Only alumni can post in Career.")
            }
            val collegeId = profile.getString("collegeId").orEmpty()
            if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")

            posts.add(
                mapOf(
                    "collegeId" to collegeId,
                    "authorId" to uid,
                    "authorName" to profile.getString("name").orEmpty(),
                    "title" to cleanTitle,
                    "body" to cleanBody,
                    "kind" to kind.wireValue,
                    "upvotedBy" to emptyList<String>(),
                    "score" to 0L,
                    "commentCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't publish this post.")
        }
    }

    override suspend fun toggleUpvote(post: CareerPost) {
        val uid = requireUid()

        try {
            firestore.runTransaction { transaction ->
                val reference = posts.document(post.id)
                val snapshot = transaction.get(reference)
                if (!snapshot.exists()) {
                    throw AppException("This post is no longer available.")
                }

                val upvoted = (snapshot.get("upvotedBy") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                val updated = if (uid in upvoted) upvoted - uid else upvoted + uid

                transaction.update(
                    reference,
                    mapOf(
                        "upvotedBy" to updated,
                        "score" to updated.size.toLong()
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

    override suspend fun getComments(postId: String): List<CareerComment> {
        requireUid()
        val blocked = blockedUids()

        return try {
            posts.document(postId)
                .collection(COMMENTS)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(CareerRepository.COMMENT_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .map { it.toComment() }
                .filter { it.authorId !in blocked }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load comments.")
        }
    }

    override suspend fun addComment(post: CareerPost, body: String) {
        val uid = requireUid()
        val cleanBody = body.trim()
        if (cleanBody.isEmpty()) throw AppException("Write a comment.")
        if (cleanBody.length > CareerRepository.MAX_COMMENT) {
            throw AppException("Comments can be up to ${CareerRepository.MAX_COMMENT} characters.")
        }

        try {
            val profile = users.document(uid).get().awaitResult()
            val batch = firestore.batch()
            batch.set(
                posts.document(post.id).collection(COMMENTS).document(),
                mapOf(
                    "authorId" to uid,
                    "authorName" to profile.getString("name").orEmpty(),
                    "body" to cleanBody,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                posts.document(post.id),
                "commentCount",
                FieldValue.increment(1)
            )
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't add your comment.")
        }
    }

    override suspend fun deleteComment(post: CareerPost, comment: CareerComment) {
        requireUid()

        try {
            val batch = firestore.batch()
            batch.delete(posts.document(post.id).collection(COMMENTS).document(comment.id))
            if (post.commentCount > 0) {
                batch.update(
                    posts.document(post.id),
                    "commentCount",
                    FieldValue.increment(-1)
                )
            }
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this comment.")
        }
    }

    private suspend fun blockedUids(): Set<String> = try {
        safetyRepository.getBlockedUids().toSet()
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        emptySet()
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private suspend fun collegeIdOf(uid: String): String {
        val snapshot = try {
            users.document(uid).get().awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your college.")
        }

        val collegeId = snapshot.getString("collegeId").orEmpty()
        if (collegeId.isBlank()) throw AppException("Your profile isn't set up yet.")
        return collegeId
    }

    private fun DocumentSnapshot.toCareerPost(): CareerPost = CareerPost(
        id = id,
        collegeId = getString("collegeId").orEmpty(),
        authorId = getString("authorId").orEmpty(),
        authorName = getString("authorName").orEmpty(),
        title = getString("title").orEmpty(),
        body = getString("body").orEmpty(),
        kind = CareerKind.fromWire(getString("kind")),
        upvotedBy = (get("upvotedBy") as? List<*>)?.filterIsInstance<String>().orEmpty(),
        score = getLong("score") ?: 0L,
        commentCount = getLong("commentCount") ?: 0L,
        createdAt = getTimestamp("createdAt")?.toDate()?.time
    )

    private fun DocumentSnapshot.toComment(): CareerComment = CareerComment(
        id = id,
        authorId = getString("authorId").orEmpty(),
        authorName = getString("authorName").orEmpty(),
        body = getString("body").orEmpty(),
        createdAt = getTimestamp("createdAt")?.toDate()?.time
    )

    private companion object {
        const val CAREER_POSTS = "careerPosts"
        const val COMMENTS = "comments"
        const val USERS = "users"
        const val ROLE_ALUMNI = "alumni"
    }
}
