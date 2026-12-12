package com.campussync.app.data.model

/** Where a moderator has taken a report. */
enum class ReportStatus(val wireValue: String, val label: String) {
    Open("open", "Open"),
    Reviewed("reviewed", "Reviewed"),
    Dismissed("dismissed", "Dismissed");

    companion object {
        fun fromWire(value: String?): ReportStatus =
            entries.firstOrNull { it.wireValue == value } ?: Open
    }
}

/**
 * A report as a moderator sees it.
 *
 * Firestore path: /reports/{reportId}. `collegeId` and `status` are part of the
 * document; reports written before the Safety iteration lack `collegeId` and are
 * therefore not listed (or readable) by a college moderator.
 */
data class ModerationReport(
    val id: String = "",
    val reporterId: String = "",
    val reportedUserId: String = "",
    val collegeId: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val reason: String = "",
    val details: String = "",
    val status: ReportStatus = ReportStatus.Open,
    val resolutionNote: String = "",
    val createdAt: Long? = null
) {
    val targetLabel: String
        get() = ReportTarget.entries.firstOrNull { it.wireValue == targetType }?.name
            ?: targetType.ifBlank { "item" }

    val reasonLabel: String
        get() = ReportReason.entries.firstOrNull { it.wireValue == reason }?.label
            ?: reason.ifBlank { "Not stated" }
}
