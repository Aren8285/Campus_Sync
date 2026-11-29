package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.domain.repository.AccountRepository
import com.campussync.app.domain.repository.DeleteResult
import com.campussync.app.domain.repository.DeleteStep
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Password changes and account deletion. Every unauthenticated or re-auth failure
 * happens before any data is removed, and the Auth user is deleted last so a
 * partial cleanup never leaves the student unable to sign in and retry.
 */
@Singleton
class FirestoreAccountRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : AccountRepository {

    private val users = firestore.collection(USERS)

    override suspend fun changePassword(currentPassword: String, newPassword: String) {
        if (newPassword.length < MIN_PASSWORD) {
            throw AppException("Use at least $MIN_PASSWORD characters for the new password.")
        }
        if (newPassword == currentPassword) {
            throw AppException("Choose a different password.")
        }

        val user = auth.currentUser ?: throw AppException("You're signed out.")
        reauthenticate(user.email, currentPassword)

        try {
            user.updatePassword(newPassword).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toAuthException("We couldn't update your password.")
        }
    }

    override suspend fun deleteAccount(
        password: String,
        deleteOwnContent: Boolean,
        onStep: (DeleteStep) -> Unit
    ): DeleteResult {
        val user = auth.currentUser ?: throw AppException("You're signed out.")
        val uid = user.uid

        // Re-authenticate before deleting anything, so a wrong password is harmless.
        reauthenticate(user.email, password)

        val failures = mutableListOf<DeleteStep>()

        suspend fun step(step: DeleteStep, block: suspend () -> Unit) {
            onStep(step)
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failures += step
            }
        }

        val profile = runCatching { users.document(uid).get().awaitResult() }.getOrNull()
        val username = profile?.getString("username").orEmpty()

        step(DeleteStep.Devices) {
            deleteQuery(users.document(uid).collection(DEVICES))
        }
        step(DeleteStep.Bookmarks) {
            deleteQuery(users.document(uid).collection(BOOKMARKS))
        }
        step(DeleteStep.Wishlist) {
            deleteQuery(users.document(uid).collection(WISHLIST))
        }
        step(DeleteStep.Preferences) {
            deleteQuery(users.document(uid).collection(SETTINGS))
        }
        step(DeleteStep.TutorProfile) {
            firestore.collection(TUTORS).document(uid).delete().awaitCompletion()
        }
        step(DeleteStep.AlumniProfile) {
            firestore.collection(ALUMNI_PROFILES).document(uid).delete().awaitCompletion()
        }
        step(DeleteStep.Follows) {
            deleteQuery(
                firestore.collection(FOLLOWS).whereEqualTo("followerId", uid)
            )
        }
        step(DeleteStep.Blocks) {
            deleteQuery(firestore.collection(BLOCKS).whereEqualTo("blockerId", uid))
        }
        step(DeleteStep.Username) {
            if (username.isNotBlank()) {
                firestore.collection(USERNAMES).document(username).delete().awaitCompletion()
            }
        }
        if (deleteOwnContent) {
            step(DeleteStep.Content) {
                deleteQuery(
                    firestore.collection(POSTS).whereEqualTo("authorId", uid),
                    limit = CONTENT_LIMIT
                )
                deleteQuery(
                    firestore.collection(STORIES).whereEqualTo("authorId", uid),
                    limit = CONTENT_LIMIT
                )
                deleteQuery(
                    firestore.collection(LISTINGS).whereEqualTo("sellerId", uid),
                    limit = CONTENT_LIMIT
                )
            }
        }
        step(DeleteStep.Profile) {
            users.document(uid).delete().awaitCompletion()
        }

        // The Auth user goes last. If this fails, the sign-in still works and the
        // student can retry the cleanup.
        onStep(DeleteStep.Account)
        try {
            user.delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toAuthException("We couldn't delete your account. Please sign in again.")
        }

        return DeleteResult(deleted = true, failedSteps = failures)
    }

    private suspend fun reauthenticate(email: String?, password: String) {
        if (email.isNullOrBlank()) {
            throw AppException("This account has no password to confirm.")
        }
        if (password.isBlank()) {
            throw AppException("Enter your current password.")
        }

        val user = auth.currentUser ?: throw AppException("You're signed out.")

        try {
            user.reauthenticate(EmailAuthProvider.getCredential(email, password))
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is FirebaseAuthInvalidCredentialsException) {
                throw AppException("Current password is incorrect.")
            }
            if (error is FirebaseAuthRecentLoginRequiredException) {
                throw AppException("Please log in again before changing this.")
            }
            throw error.toAuthException("We couldn't confirm your password.")
        }
    }

    /** Deletes at most [limit] documents from a collection or query in one batch. */
    private suspend fun deleteQuery(
        target: Any,
        limit: Long = CLEANUP_LIMIT
    ) {
        val documents = when (target) {
            is CollectionReference -> target.limit(limit).get().awaitResult().documents
            is Query -> target.limit(limit).get().awaitResult().documents
            else -> return
        }
        if (documents.isEmpty()) return

        val batch = firestore.batch()
        documents.forEach { batch.delete(it.reference) }
        batch.commit().awaitCompletion()
    }

    private companion object {
        const val USERS = "users"
        const val DEVICES = "devices"
        const val BOOKMARKS = "bookmarks"
        const val WISHLIST = "wishlist"
        const val SETTINGS = "settings"
        const val TUTORS = "tutors"
        const val ALUMNI_PROFILES = "alumniProfiles"
        const val FOLLOWS = "follows"
        const val BLOCKS = "blocks"
        const val USERNAMES = "usernames"
        const val POSTS = "posts"
        const val STORIES = "stories"
        const val LISTINGS = "listings"
        const val CLEANUP_LIMIT = 200L
        const val CONTENT_LIMIT = 100L
        const val MIN_PASSWORD = 8
    }
}
