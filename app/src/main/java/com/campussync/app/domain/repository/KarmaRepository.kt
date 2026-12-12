package com.campussync.app.domain.repository

import com.campussync.app.core.karma.KarmaFlair
import com.campussync.app.data.model.KarmaEntry
import com.campussync.app.data.model.UserProfile

interface KarmaRepository {
    /** Newest first, for the My karma screen. */
    suspend fun getMyEntries(limit: Int = ENTRY_LIMIT): List<KarmaEntry>

    /** Top students in my college by karma. */
    suspend fun getLeaderboard(limit: Int = LEADERBOARD_LIMIT): List<UserProfile>

    /** Sets a cosmetic flair the caller has unlocked, or null to clear it. */
    suspend fun setFlair(flair: KarmaFlair?)

    companion object {
        const val ENTRY_LIMIT = 30
        const val LEADERBOARD_LIMIT = 20
    }
}
