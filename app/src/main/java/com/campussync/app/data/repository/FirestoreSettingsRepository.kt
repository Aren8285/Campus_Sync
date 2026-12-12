package com.campussync.app.data.repository

import android.content.Context
import coil3.SingletonImageLoader
import com.campussync.app.data.local.AppSettingsStore
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.LocalSettings
import com.campussync.app.data.model.MessagePrivacy
import com.campussync.app.data.model.UserPreferences
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.KarmaRepository
import com.campussync.app.domain.repository.SettingsRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Singleton
class FirestoreSettingsRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val appSettings: AppSettingsStore,
    private val karmaRepository: KarmaRepository,
    @param:ApplicationContext private val context: Context
) : SettingsRepository {

    private val users = firestore.collection(USERS)
    private val blocks = firestore.collection(BLOCKS)

    override suspend fun getPreferences(): UserPreferences? {
        val uid = requireUid()

        return try {
            val snapshot = preferencesRef(uid).get().awaitResult()
            if (!snapshot.exists()) return null

            UserPreferences(
                messagePrivacy = MessagePrivacy.fromWire(snapshot.getString("messagePrivacy")),
                profileVisibility = snapshot.getString("profileVisibility") ?: "college",
                showTyping = snapshot.getBoolean("showTyping") ?: true,
                ghostDefault = snapshot.getBoolean("ghostDefault") ?: false,
                notifyMessages = snapshot.getBoolean("notifyMessages") ?: true,
                notifyEvents = snapshot.getBoolean("notifyEvents") ?: true,
                notifyCampusAlerts = snapshot.getBoolean("notifyCampusAlerts") ?: true,
                notifySos = snapshot.getBoolean("notifySos") ?: true,
                notifyMentorship = snapshot.getBoolean("notifyMentorship") ?: true,
                quietHoursEnabled = snapshot.getBoolean("quietHoursEnabled") ?: false,
                quietStart = snapshot.getLong("quietStart")?.toInt() ?: 22 * 60,
                quietEnd = snapshot.getLong("quietEnd")?.toInt() ?: 7 * 60
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your privacy settings.")
        }
    }

    override suspend fun savePreferences(preferences: UserPreferences) {
        val uid = requireUid()

        try {
            preferencesRef(uid).set(
                mapOf(
                    "messagePrivacy" to preferences.messagePrivacy.wireValue,
                    // The only value the rules accept; kept explicit in the document.
                    "profileVisibility" to "college",
                    "showTyping" to preferences.showTyping,
                    "ghostDefault" to preferences.ghostDefault,
                    "notifyMessages" to preferences.notifyMessages,
                    "notifyEvents" to preferences.notifyEvents,
                    "notifyCampusAlerts" to preferences.notifyCampusAlerts,
                    "notifySos" to preferences.notifySos,
                    "notifyMentorship" to preferences.notifyMentorship,
                    "quietHoursEnabled" to preferences.quietHoursEnabled,
                    "quietStart" to preferences.quietStart,
                    "quietEnd" to preferences.quietEnd,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't save your privacy settings.")
        }
    }

    override suspend fun mirrorNotifications(settings: LocalSettings) {
        val uid = requireUid()

        try {
            // Merge keeps the privacy fields the Notifications screen does not own.
            val values = mutableMapOf<String, Any>(
                "notifyMessages" to settings.messages,
                "notifyEvents" to settings.events,
                "notifyCampusAlerts" to settings.campusAlerts,
                "notifySos" to settings.sos,
                "notifyMentorship" to settings.mentorship,
                "quietHoursEnabled" to settings.quietHoursEnabled,
                "quietStart" to settings.quietStartMinutes,
                "quietEnd" to settings.quietEndMinutes,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            // A first notification change may create the document before the
            // Privacy screen ever ran. Rules require a complete document, so fill
            // the privacy defaults only when nothing is there yet.
            val existing = preferencesRef(uid).get().awaitResult()
            if (!existing.exists()) {
                values["messagePrivacy"] = MessagePrivacy.Everyone.wireValue
                values["profileVisibility"] = "college"
                values["showTyping"] = settings.showTyping
                values["ghostDefault"] = settings.ghostDefault
            }

            preferencesRef(uid).set(values, SetOptions.merge()).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            // The local copy is already saved; a mirror failure must not break it.
            throw error.toFirestoreException("We couldn't sync your notification settings.")
        }
    }

    override suspend fun getBlockedUsers(): List<UserProfile> {
        val uid = requireUid()

        return try {
            val blockedUids = blocks
                .whereEqualTo("blockerId", uid)
                .limit(SettingsRepository.BLOCK_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.getString("blockedId") }
                .filter { it.isNotBlank() }

            if (blockedUids.isEmpty()) {
                emptyList()
            } else {
                // One query per 30 IDs instead of a document read per blocked
                // student. The rules still prove each profile is in the college.
                blockedUids.chunked(30).flatMap { chunk ->
                    users.whereIn(FieldPath.documentId(), chunk)
                        .get()
                        .awaitResult()
                        .documents
                        .map { it.toUserProfile() }
                }.sortedBy { it.name.lowercase() }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your blocked students.")
        }
    }

    override suspend fun exportData(): File = withContext(Dispatchers.IO) {
        val uid = requireUid()

        try {
            val profile = users.document(uid).get().awaitResult()
            val preferences = preferencesRef(uid).get().awaitResult()
            val karma = karmaRepository.getMyEntries(limit = EXPORT_KARMA_LIMIT)

            val profileJson = JSONObject().apply {
                put("uid", profile.id)
                put("name", profile.getString("name").orEmpty())
                put("username", profile.getString("username").orEmpty())
                put("collegeId", profile.getString("collegeId").orEmpty())
                put("department", profile.getString("department").orEmpty())
                put("year", profile.getString("year").orEmpty())
                put("graduationYear", profile.getLong("graduationYear") ?: 0L)
                put("graduationMonth", profile.getLong("graduationMonth") ?: 5L)
                put("bio", profile.getString("bio").orEmpty())
                put("role", profile.getString("role").orEmpty())
                put("karma", profile.getLong("karma") ?: 0L)
                put(
                    "badges",
                    JSONArray(
                        (profile.get("badges") as? List<*>)
                            ?.filterIsInstance<String>()
                            .orEmpty()
                    )
                )
                put("alumniSince", profile.getTimestamp("alumniSince")?.toDate()?.time)
                put("createdAt", profile.getTimestamp("createdAt")?.toDate()?.time)
            }

            val preferencesJson = JSONObject().apply {
                if (preferences.exists()) {
                    put("messagePrivacy", preferences.getString("messagePrivacy") ?: "everyone")
                    put("profileVisibility", preferences.getString("profileVisibility") ?: "college")
                    put("showTyping", preferences.getBoolean("showTyping") ?: true)
                    put("ghostDefault", preferences.getBoolean("ghostDefault") ?: false)
                    put("notifyMessages", preferences.getBoolean("notifyMessages") ?: true)
                    put("notifyEvents", preferences.getBoolean("notifyEvents") ?: true)
                    put(
                        "notifyCampusAlerts",
                        preferences.getBoolean("notifyCampusAlerts") ?: true
                    )
                    put("notifySos", preferences.getBoolean("notifySos") ?: true)
                    put("notifyMentorship", preferences.getBoolean("notifyMentorship") ?: true)
                    put(
                        "quietHoursEnabled",
                        preferences.getBoolean("quietHoursEnabled") ?: false
                    )
                    put("quietStart", preferences.getLong("quietStart") ?: 22 * 60)
                    put("quietEnd", preferences.getLong("quietEnd") ?: 7 * 60)
                }
            }

            val local = appSettings.cached
            val localJson = JSONObject().apply {
                put("theme", local.theme.wireValue)
                put("fontSize", local.fontSize.wireValue)
                put("messages", local.messages)
                put("events", local.events)
                put("campusAlerts", local.campusAlerts)
                put("sos", local.sos)
                put("mentorship", local.mentorship)
                put("quietHoursEnabled", local.quietHoursEnabled)
                put("quietStart", local.quietStartMinutes)
                put("quietEnd", local.quietEndMinutes)
                put("showTyping", local.showTyping)
                put("ghostDefault", local.ghostDefault)
            }

            val karmaJson = JSONArray()
            karma.forEach { entry ->
                karmaJson.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("delta", entry.delta)
                        put("reason", entry.reason?.wireValue.orEmpty())
                        put("refType", entry.refType)
                        put("refId", entry.refId)
                        put("createdAt", entry.createdAt)
                    }
                )
            }

            val export = JSONObject().apply {
                put("app", "CampusSync")
                put("exportedAt", System.currentTimeMillis())
                put("account", JSONObject().put("email", auth.currentUser?.email.orEmpty()))
                put("profile", profileJson)
                put("preferences", preferencesJson)
                put("localSettings", localJson)
                put("karma", karmaJson)
            }

            val directory = File(context.cacheDir, EXPORT_FOLDER).apply { mkdirs() }
            val file = File(directory, EXPORT_FILE)
            file.writeText(export.toString(2))
            file
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't build your data export.")
        }
    }

    override suspend fun clearImageCache() {
        withContext(Dispatchers.IO) {
            val loader = SingletonImageLoader.get(context)
            runCatching { loader.memoryCache?.clear() }
            runCatching { loader.diskCache?.clear() }
        }
    }

    private fun preferencesRef(uid: String) = users.document(uid)
        .collection(SETTINGS)
        .document(PREFERENCES)

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private companion object {
        const val USERS = "users"
        const val BLOCKS = "blocks"
        const val SETTINGS = "settings"
        const val PREFERENCES = "preferences"
        const val EXPORT_FOLDER = "exports"
        const val EXPORT_FILE = "campus_sync_data.json"
        const val EXPORT_KARMA_LIMIT = 100
    }
}
