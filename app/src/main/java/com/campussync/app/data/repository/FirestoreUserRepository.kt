package com.campussync.app.data.repository

import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.ProfileUpdate
import com.campussync.app.data.model.UserProfile
import com.campussync.app.core.util.UsernameValidator
import com.campussync.app.domain.repository.UserRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

@Singleton
class FirestoreUserRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : UserRepository {

    private val users = firestore.collection(USERS)
    private val usernames = firestore.collection(USERNAMES)
    private val follows = firestore.collection(FOLLOWS)

    override fun observeUser(uid: String): Flow<UserProfile?> = callbackFlow {
        val registration = users.document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(
                    error.toFirestoreException(
                        "We couldn't load this profile. Please try again."
                    )
                )
                return@addSnapshotListener
            }

            trySend(snapshot?.takeIf { it.exists() }?.toUserProfile())
        }

        awaitClose { registration.remove() }
    }

    override suspend fun getUser(uid: String): UserProfile? {
        try {
            val snapshot = users.document(uid).get().awaitResult()
            return if (snapshot.exists()) snapshot.toUserProfile() else null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this profile.")
        }
    }

    override suspend fun getUsers(uids: List<String>, collegeId: String): List<UserProfile> {
        val ids = uids.filter { it.isNotBlank() && '/' !in it }.distinct()
        require(ids.size <= 30) { "Load at most 30 profiles at a time." }
        // A deleted or inaccessible account must not hide every other liker.
        // Bound concurrent reads instead of a document-ID query that can reject
        // the entire page when just one account is unavailable.
        return kotlinx.coroutines.coroutineScope {
            ids.chunked(8).flatMap { batch ->
                batch.map { id ->
                    async {
                        try {
                            users.document(id).get().awaitResult().takeIf { it.exists() }
                                ?.toUserProfile()?.takeIf { it.collegeId == collegeId }
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            if (error is com.google.firebase.firestore.FirebaseFirestoreException &&
                                error.code in setOf(
                                    com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED,
                                    com.google.firebase.firestore.FirebaseFirestoreException.Code.NOT_FOUND
                                )) null
                            else throw error.toFirestoreException("We couldn't load these people. Please try again.")
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }
    }

    override suspend fun isUsernameAvailable(username: String): Boolean {
        val normalized = UsernameValidator.normalize(username)
        try {
            val snapshot = usernames.document(normalized).get().awaitResult()
            return !snapshot.exists()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException(
                "We couldn't check that username. Please try again."
            )
        }
    }

    override suspend fun createProfile(profile: UserProfile) {
        val username = UsernameValidator.normalize(profile.username)

        try {
            val usernameRef = usernames.document(username)
            if (usernameRef.get().awaitResult().exists()) {
                throw AppException("That username is already taken. Please choose another.")
            }

            val batch = firestore.batch()
            batch.set(
                users.document(profile.uid),
                mapOf(
                    "name" to profile.name.trim(),
                    "username" to username,
                    "collegeId" to profile.collegeId,
                    "department" to profile.department.trim(),
                    "year" to profile.year,
                    "graduationYear" to profile.graduationYear,
                    "graduationMonth" to profile.graduationMonth,
                    "bio" to profile.bio.trim(),
                    "avatarUrl" to "",
                    // Skills are searched with array-contains, so they are stored
                    // in one case only.
                    "skills" to profile.skills.normalized(),
                    "interests" to profile.interests.normalized(),
                    "role" to ROLE_STUDENT,
                    "badges" to emptyList<String>(),
                    "karma" to 0L,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(usernameRef, mapOf("uid" to profile.uid))
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException(
                "We couldn't save your profile. That username may have just been taken."
            )
        }
    }

    override suspend fun updateProfile(current: UserProfile, update: ProfileUpdate) {
        val newUsername = UsernameValidator.normalize(update.username)

        try {
            if (newUsername != current.username) {
                val existing = usernames.document(newUsername).get().awaitResult()
                if (existing.exists()) {
                    throw AppException("That username is already taken. Please choose another.")
                }
            }

            val batch = firestore.batch()
            batch.update(
                users.document(current.uid),
                mapOf(
                    "name" to update.name.trim(),
                    "username" to newUsername,
                    "department" to update.department.trim(),
                    "year" to update.year,
                    "graduationYear" to update.graduationYear,
                    "graduationMonth" to update.graduationMonth,
                    "bio" to update.bio.trim(),
                    "avatarUrl" to update.avatarUrl.trim(),
                    "skills" to update.skills.normalized(),
                    "interests" to update.interests.normalized(),
                    "emergencyContactName" to update.emergencyContactName.trim(),
                    "emergencyContactPhone" to update.emergencyContactPhone.trim()
                )
            )

            if (newUsername != current.username) {
                batch.set(usernames.document(newUsername), mapOf("uid" to current.uid))
                if (current.username.isNotBlank()) {
                    batch.delete(usernames.document(current.username))
                }
            }

            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException(
                "We couldn't save your changes. That username may have just been taken."
            )
        }
    }

    override suspend fun convertToAlumniIfDue(profile: UserProfile) {
        if (profile.role != ROLE_STUDENT) return

        val graduation = try {
            YearMonth.of(profile.graduationYear, profile.graduationMonth.coerceIn(1, 12))
        } catch (_: Exception) {
            return
        }

        // The month itself still counts as studying; the conversion happens after.
        if (!graduation.isBefore(YearMonth.now())) return

        try {
            users.document(profile.uid)
                .update(
                    mapOf(
                        "role" to ROLE_ALUMNI,
                        "alumniSince" to FieldValue.serverTimestamp()
                    )
                )
                .awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update your alumni status.")
        }
    }

    override suspend fun setFollowing(uid: String, following: Boolean) {
        val myUid = requireUid()
        if (uid.isBlank()) throw AppException("This student could not be found.")
        if (uid == myUid) throw AppException("You can't follow yourself.")

        val reference = follows.document(followId(myUid, uid))
        try {
            if (following) {
                reference.set(
                    mapOf(
                        "followerId" to myUid,
                        "followeeId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).awaitCompletion()
            } else {
                reference.delete().awaitCompletion()
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException(
                if (following) {
                    "We couldn't follow this student. Please try again."
                } else {
                    "We couldn't unfollow this student. Please try again."
                }
            )
        }
    }

    override suspend fun isFollowing(uid: String): Boolean {
        val myUid = requireUid()
        if (uid.isBlank() || uid == myUid) return false

        return try {
            !follows.whereEqualTo("followerId", myUid)
                .whereEqualTo("followeeId", uid).limit(1)
                .get().awaitResult().isEmpty
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't check this student.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private fun followId(followerId: String, followeeId: String): String =
        "${followerId}_$followeeId"

    /** Skills and interests are tags: trimmed, lowercase, without duplicates. */
    private fun List<String>.normalized(): List<String> =
        map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct()

    private companion object {
        const val USERS = "users"
        const val USERNAMES = "usernames"
        const val FOLLOWS = "follows"
        const val ROLE_STUDENT = "student"
        const val ROLE_ALUMNI = "alumni"
    }
}
