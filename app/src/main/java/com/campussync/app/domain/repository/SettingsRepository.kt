package com.campussync.app.domain.repository

import com.campussync.app.data.model.LocalSettings
import com.campussync.app.data.model.UserPreferences
import com.campussync.app.data.model.UserProfile
import java.io.File

/**
 * The owner's settings document at `users/{uid}/settings/preferences`, the
 * blocked-student list, and the data export. Every operation is owner-only.
 */
interface SettingsRepository {
    /** The owner's preferences, or null when the document does not exist yet. */
    suspend fun getPreferences(): UserPreferences?

    suspend fun savePreferences(preferences: UserPreferences)

    /** Copies the notification choices into the preferences document. */
    suspend fun mirrorNotifications(settings: LocalSettings)

    /** Blocked students with their names, newest block first. */
    suspend fun getBlockedUsers(): List<UserProfile>

    /** Writes profile + settings + karma history as JSON into the app cache. */
    suspend fun exportData(): File

    /** Clears Coil's memory and disk image caches. */
    suspend fun clearImageCache()

    companion object {
        const val BLOCK_LIMIT = 50
    }
}
