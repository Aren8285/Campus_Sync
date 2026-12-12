package com.campussync.app.data.model

/** How urgent a college broadcast is. */
enum class CampusAlertSeverity(val wireValue: String, val label: String) {
    Info("info", "Info"),
    Warning("warning", "Warning"),
    Urgent("urgent", "Urgent");

    companion object {
        fun fromWire(value: String?): CampusAlertSeverity =
            entries.firstOrNull { it.wireValue == value } ?: Info
    }
}

/**
 * A college-wide safety notice written by security or an admin.
 *
 * Firestore path: /campusAlerts/{alertId}
 */
data class CampusAlert(
    val id: String = "",
    val collegeId: String = "",
    val title: String = "",
    val body: String = "",
    val severity: CampusAlertSeverity = CampusAlertSeverity.Info,
    val authorId: String = "",
    val authorName: String = "",
    val authorBadge: String = "",
    val createdAt: Long? = null,
    val expiresAt: Long? = null
) {
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean =
        expiresAt != null && expiresAt <= now
}
