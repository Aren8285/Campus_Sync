package com.campussync.app.domain.repository

import com.campussync.app.data.model.ProfileUpdate
import com.campussync.app.data.model.UserProfile
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    fun observeUser(uid: String): Flow<UserProfile?>

    suspend fun getUser(uid: String): UserProfile?

    /** One bounded page of accessible college profiles, in the requested order. */
    suspend fun getUsers(uids: List<String>, collegeId: String): List<UserProfile>

    suspend fun isUsernameAvailable(username: String): Boolean

    suspend fun createProfile(profile: UserProfile)

    suspend fun updateProfile(current: UserProfile, update: ProfileUpdate)

    /**
     * Turns the owner's profile into an alumni profile once their graduation
     * month has passed. Rules repeat the date check, so a modified client cannot
     * make anyone an alumnus early. Does nothing for an existing alumnus.
     */
    suspend fun convertToAlumniIfDue(profile: UserProfile)

    /** True when the signed-in student follows [uid]. */
    suspend fun isFollowing(uid: String): Boolean

    suspend fun setFollowing(uid: String, following: Boolean)
}
