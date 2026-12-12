package com.campussync.app.core.notifications

import com.campussync.app.data.model.LocalSettings
import java.util.Calendar

/**
 * A synchronous snapshot of the local notification settings.
 *
 * Notification builders and the WorkManager worker cannot suspend to read
 * DataStore, so [AppSettingsStore] updates this gate whenever settings change.
 * The gate is a guard rail for honest clients; it is not a security boundary.
 */
object NotificationGate {

    @Volatile
    private var settings = LocalSettings()

    fun update(value: LocalSettings) {
        settings = value
    }

    fun messagesEnabled(): Boolean = settings.messages

    fun eventsEnabled(): Boolean = settings.events

    fun sosEnabled(): Boolean = settings.sos

    fun campusAlertsEnabled(): Boolean = settings.campusAlerts

    /** True in the quiet window, using the phone's local clock. */
    fun inQuietHours(): Boolean {
        val calendar = Calendar.getInstance()
        val minuteOfDay = calendar.get(Calendar.HOUR_OF_DAY) * 60 +
            calendar.get(Calendar.MINUTE)
        return settings.isQuietAt(minuteOfDay)
    }
}
