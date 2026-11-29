package com.campussync.app.domain.repository

import com.campussync.app.data.model.CampusAlert
import com.campussync.app.data.model.CampusAlertSeverity

data class CampusAlertCursor(val createdAt: Long)

data class CampusAlertPage(val alerts: List<CampusAlert>, val next: CampusAlertCursor?)

/** College-wide safety broadcasts written by security or admins. */
interface CampusAlertRepository {
    /** One page of campus alerts for the signed-in student's college, newest first. */
    suspend fun getAlerts(cursor: CampusAlertCursor?): CampusAlertPage

    /** Recent urgent alerts, so Home can show the newest unexpired one. */
    suspend fun getUrgent(limit: Long = 5): List<CampusAlert>

    suspend fun create(
        title: String,
        body: String,
        severity: CampusAlertSeverity,
        expiresAt: Long?
    )

    suspend fun delete(alertId: String)

    companion object {
        const val PAGE_SIZE = 10
    }
}
