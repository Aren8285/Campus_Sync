package com.campussync.app.data.model

/** The lifecycle of a Campus SOS alert. */
enum class SosStatus(val wireValue: String, val label: String) {
    Active("active", "Active"),
    Acknowledged("acknowledged", "Acknowledged"),
    Resolved("resolved", "Resolved"),
    Cancelled("cancelled", "Cancelled");

    val isOpen: Boolean get() = this == Active || this == Acknowledged

    companion object {
        fun fromWire(value: String?): SosStatus =
            entries.firstOrNull { it.wireValue == value } ?: Active
    }
}

/**
 * One Campus SOS alert.
 *
 * Firestore path: /sosAlerts/{alertId}. The document ID is the student's UID, so
 * a student can only ever have one alert document and a new SOS overwrites the
 * old one after it is cancelled or resolved.
 */
data class SosAlert(
    val id: String = "",
    val collegeId: String = "",
    val userId: String = "",
    val userName: String = "",
    val username: String = "",
    val phone: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationNote: String = "",
    val status: SosStatus = SosStatus.Active,
    val acknowledgedBy: String? = null,
    val acknowledgedByName: String = "",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
) {
    val hasLocation: Boolean get() = latitude != null && longitude != null
}
