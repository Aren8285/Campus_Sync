package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.Notice
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.NoticeCursor
import com.campussync.app.domain.repository.NoticePage
import com.campussync.app.domain.repository.NoticeRepository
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
class FirestoreNoticeRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : NoticeRepository {

    private val notices = firestore.collection(NOTICES)

    override suspend fun getNotices(
        collegeId: String,
        cursor: NoticeCursor?,
        pageSize: Int
    ): NoticePage {
        requireUid()
        if (collegeId.isBlank()) {
            throw AppException("Finish your profile before opening notices.")
        }

        try {
            var query = notices
                .whereEqualTo("collegeId", collegeId)
                .orderBy("pinned", Query.Direction.DESCENDING)
                .orderBy("createdAt", Query.Direction.DESCENDING)

            if (cursor != null) {
                query = query.startAfter(cursor.pinned, Timestamp(Date(cursor.createdAt)))
            }

            val snapshot = query.limit(pageSize.toLong()).get().awaitResult()
            val mapped = snapshot.documents.mapNotNull { it.toNotice() }
            val last = mapped.lastOrNull()
            val nextCursor = if (mapped.size >= pageSize && last?.createdAt != null) {
                NoticeCursor(pinned = last.pinned, createdAt = last.createdAt)
            } else {
                null
            }

            return NoticePage(notices = mapped, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't load the notices.")
        }
    }

    override suspend fun createNotice(
        author: UserProfile,
        title: String,
        body: String
    ): String {
        val uid = requireUid()
        if (author.uid != uid) {
            throw AppException("Your profile doesn't match this account. Please log in again.")
        }

        val cleanTitle = title.trim()
        val cleanBody = body.trim()

        if (cleanTitle.isBlank()) throw AppException("Give your notice a title.")
        if (cleanTitle.length > MAX_TITLE_LENGTH) {
            throw AppException("Titles can be up to $MAX_TITLE_LENGTH characters.")
        }
        if (cleanBody.isBlank()) throw AppException("Write the notice first.")
        if (cleanBody.length > MAX_BODY_LENGTH) {
            throw AppException("Notices can be up to $MAX_BODY_LENGTH characters.")
        }

        try {
            val reference = notices.document()
            reference.set(
                mapOf(
                    "collegeId" to author.collegeId,
                    "title" to cleanTitle,
                    "body" to cleanBody,
                    "authorId" to uid,
                    "authorName" to author.name,
                    "pinned" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).awaitResult()

            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't post your notice. Please try again.")
        }
    }

    override suspend fun setPinned(noticeId: String, pinned: Boolean) {
        requireUid()

        try {
            notices.document(noticeId).update("pinned", pinned).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update the pin.")
        }
    }

    override suspend fun deleteNotice(noticeId: String) {
        requireUid()

        try {
            notices.document(noticeId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this notice.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private fun DocumentSnapshot.toNotice(): Notice? {
        if (!exists()) return null

        return Notice(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            title = getString("title").orEmpty(),
            body = getString("body").orEmpty(),
            authorId = getString("authorId").orEmpty(),
            authorName = getString("authorName").orEmpty(),
            pinned = getBoolean("pinned") ?: false,
            createdAt = getTimestamp("createdAt")?.toDate()?.time
        )
    }

    private companion object {
        const val NOTICES = "notices"
        const val MAX_TITLE_LENGTH = 120
        const val MAX_BODY_LENGTH = 2000
    }
}
