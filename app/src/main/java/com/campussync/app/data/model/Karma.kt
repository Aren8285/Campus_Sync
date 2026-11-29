package com.campussync.app.data.model

import com.campussync.app.core.karma.KarmaReason

/**
 * One karma award. Ledger entries are create-only. They are readable by the
 * student who received the karma, and by the student who caused the award so the
 * app can skip a repeat.
 *
 * Firestore path: /karmaLedger/{entryId}
 */
data class KarmaEntry(
    val id: String = "",
    val userId: String = "",
    val collegeId: String = "",
    val delta: Long = 0L,
    val reason: KarmaReason? = null,
    val refType: String = "",
    val refId: String = "",
    val actorId: String = "",
    val createdAt: Long? = null
)
