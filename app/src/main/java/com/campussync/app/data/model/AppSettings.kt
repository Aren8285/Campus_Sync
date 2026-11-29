package com.campussync.app.data.model

/** How the app chooses its light or dark palette. */
enum class ThemeMode(val wireValue: String) {
    System("system"),
    Light("light"),
    Dark("dark");

    companion object {
        fun fromWire(value: String?): ThemeMode =
            entries.firstOrNull { it.wireValue == value } ?: System
    }
}

/** The app-wide text size step. */
enum class FontSize(val wireValue: String, val scale: Float) {
    Small("small", 0.9f),
    Default("default", 1f),
    Large("large", 1.15f);

    companion object {
        fun fromWire(value: String?): FontSize =
            entries.firstOrNull { it.wireValue == value } ?: Default
    }
}

/** Who may start a direct chat with this student. */
enum class MessagePrivacy(val wireValue: String) {
    Everyone("everyone"),
    Followers("followers");

    companion object {
        fun fromWire(value: String?): MessagePrivacy =
            entries.firstOrNull { it.wireValue == value } ?: Everyone
    }
}

/**
 * Settings that live only on this device. Firestore mirrors the notification and
 * privacy choices into `/users/{uid}/settings/preferences`; appearance stays local
 * because it follows the phone, not the account.
 */
data class LocalSettings(
    val theme: ThemeMode = ThemeMode.System,
    val fontSize: FontSize = FontSize.Default,
    val messages: Boolean = true,
    val events: Boolean = true,
    val campusAlerts: Boolean = true,
    val sos: Boolean = true,
    val mentorship: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStartMinutes: Int = 22 * 60,
    val quietEndMinutes: Int = 7 * 60,
    val showTyping: Boolean = true,
    val ghostDefault: Boolean = false
) {
    /** Quiet hours may wrap past midnight. Equal start and end means never quiet. */
    fun isQuietAt(minuteOfDay: Int): Boolean {
        if (!quietHoursEnabled || quietStartMinutes == quietEndMinutes) return false
        return if (quietStartMinutes < quietEndMinutes) {
            minuteOfDay >= quietStartMinutes && minuteOfDay < quietEndMinutes
        } else {
            minuteOfDay >= quietStartMinutes || minuteOfDay < quietEndMinutes
        }
    }
}

/**
 * The owner-only document at `/users/{uid}/settings/preferences`.
 *
 * Rules enforce `profileVisibility = "college"`, so the UI never offers another
 * option. Notification values are mirrored here for the owner's other devices.
 */
data class UserPreferences(
    val messagePrivacy: MessagePrivacy = MessagePrivacy.Everyone,
    val profileVisibility: String = "college",
    val showTyping: Boolean = true,
    val ghostDefault: Boolean = false,
    val notifyMessages: Boolean = true,
    val notifyEvents: Boolean = true,
    val notifyCampusAlerts: Boolean = true,
    val notifySos: Boolean = true,
    val notifyMentorship: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStart: Int = 22 * 60,
    val quietEnd: Int = 7 * 60
)
