package com.campussync.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.campussync.app.core.notifications.NotificationGate
import com.campussync.app.data.model.FontSize
import com.campussync.app.data.model.LocalSettings
import com.campussync.app.data.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

private val Context.appSettingsDataStore by preferencesDataStore(name = "app_settings")

/**
 * Device-local settings: appearance, notification switches, quiet hours, and the
 * two privacy choices the composers and chat need immediately. Firestore keeps the
 * owner's copy in `users/{uid}/settings/preferences`; this store is the fast,
 * offline copy the app runs on.
 */
@Singleton
class AppSettingsStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var cached: LocalSettings = LocalSettings()
        private set

    val settings: Flow<LocalSettings> = context.appSettingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            LocalSettings(
                theme = ThemeMode.fromWire(preferences[Keys.theme]),
                fontSize = FontSize.fromWire(preferences[Keys.fontSize]),
                messages = preferences[Keys.messages] ?: true,
                events = preferences[Keys.events] ?: true,
                campusAlerts = preferences[Keys.campusAlerts] ?: true,
                sos = preferences[Keys.sos] ?: true,
                mentorship = preferences[Keys.mentorship] ?: true,
                quietHoursEnabled = preferences[Keys.quietEnabled] ?: false,
                quietStartMinutes = preferences[Keys.quietStart] ?: (22 * 60),
                quietEndMinutes = preferences[Keys.quietEnd] ?: (7 * 60),
                showTyping = preferences[Keys.showTyping] ?: true,
                ghostDefault = preferences[Keys.ghostDefault] ?: false
            )
        }
        .onEach { value ->
            cached = value
            NotificationGate.update(value)
        }
        .distinctUntilChanged()

    init {
        // Keeps cached and the notification gate warm even before a screen opens.
        scope.launch { settings.collect { } }
    }

    suspend fun setTheme(value: ThemeMode) = edit { it[Keys.theme] = value.wireValue }

    suspend fun setFontSize(value: FontSize) = edit { it[Keys.fontSize] = value.wireValue }

    suspend fun setMessages(value: Boolean) = edit { it[Keys.messages] = value }

    suspend fun setEvents(value: Boolean) = edit { it[Keys.events] = value }

    suspend fun setCampusAlerts(value: Boolean) = edit { it[Keys.campusAlerts] = value }

    suspend fun setSos(value: Boolean) = edit { it[Keys.sos] = value }

    suspend fun setMentorship(value: Boolean) = edit { it[Keys.mentorship] = value }

    suspend fun setQuietHours(enabled: Boolean, startMinutes: Int, endMinutes: Int) = edit {
        it[Keys.quietEnabled] = enabled
        it[Keys.quietStart] = startMinutes.coerceIn(0, 24 * 60 - 1)
        it[Keys.quietEnd] = endMinutes.coerceIn(0, 24 * 60 - 1)
    }

    suspend fun setShowTyping(value: Boolean) = edit { it[Keys.showTyping] = value }

    suspend fun setGhostDefault(value: Boolean) = edit { it[Keys.ghostDefault] = value }

    /** Applies the owner's Firestore privacy mirror when it is loaded. */
    suspend fun applyRemotePrivacy(showTyping: Boolean, ghostDefault: Boolean) = edit {
        it[Keys.showTyping] = showTyping
        it[Keys.ghostDefault] = ghostDefault
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.appSettingsDataStore.edit(block)
    }

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val fontSize = stringPreferencesKey("font_size")
        val messages = booleanPreferencesKey("notify_messages")
        val events = booleanPreferencesKey("notify_events")
        val campusAlerts = booleanPreferencesKey("notify_campus_alerts")
        val sos = booleanPreferencesKey("notify_sos")
        val mentorship = booleanPreferencesKey("notify_mentorship")
        val quietEnabled = booleanPreferencesKey("quiet_enabled")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val showTyping = booleanPreferencesKey("show_typing")
        val ghostDefault = booleanPreferencesKey("ghost_default")
    }
}
