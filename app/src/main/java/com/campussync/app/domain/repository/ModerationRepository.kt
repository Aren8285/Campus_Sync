package com.campussync.app.domain.repository

import com.campussync.app.data.model.ModerationReport
import com.campussync.app.data.model.ReportStatus

data class ModerationCursor(val createdAt: Long)

data class ModerationPage(
    val reports: List<ModerationReport>,
    val next: ModerationCursor?
)

/** Report triage for security and admins. */
interface ModerationRepository {
    /** Reports for the signed-in moderator's college, newest first, 20 per page. */
    suspend fun getReports(cursor: ModerationCursor?): ModerationPage

    suspend fun updateReport(reportId: String, status: ReportStatus, resolutionNote: String)

    companion object {
        const val PAGE_SIZE = 20
    }
}
