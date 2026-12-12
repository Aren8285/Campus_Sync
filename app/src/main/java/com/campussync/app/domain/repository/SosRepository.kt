package com.campussync.app.domain.repository

import com.campussync.app.data.model.SosAlert
import kotlinx.coroutines.flow.Flow

/** Where the previous SOS history page ended. */
data class SosCursor(val updatedAt: Long)

data class SosPage(val alerts: List<SosAlert>, val next: SosCursor?)

/**
 * Campus SOS alerts.
 *
 * One document per student: the alert ID is the student's UID, so a new SOS
 * overwrites the previous one once it is cancelled or resolved.
 */
interface SosRepository {
    /** The signed-in student's alert document, or null when they never sent one. */
    suspend fun myAlert(): SosAlert?

    suspend fun send(locationNote: String, latitude: Double?, longitude: Double?): SosAlert

    /** The owner cancels their own active alert. */
    suspend fun cancel()

    suspend fun acknowledge(alertId: String)

    suspend fun resolve(alertId: String)

    /**
     * Open alerts (active and acknowledged) for the signed-in moderator's college.
     * Emits an empty list for a student who is not security or an admin, because
     * they are not allowed to read alerts.
     */
    fun observeOpenAlerts(): Flow<List<SosAlert>>

    /** Resolved and cancelled alerts, newest first. Moderators only. */
    suspend fun getHistory(cursor: SosCursor?): SosPage

    companion object {
        const val PAGE_SIZE = 20
        const val OPEN_LIMIT = 50
    }
}
