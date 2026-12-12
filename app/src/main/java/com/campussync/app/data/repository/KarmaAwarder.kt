package com.campussync.app.data.repository

import com.campussync.app.core.karma.KarmaPolicy
import com.campussync.app.core.karma.KarmaReason
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.WriteBatch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Appends the karma ledger entry, the daily counter and the receiver's karma
 * increase to an existing batch or transaction, so the action and the award are
 * atomic.
 *
 * Rules re-check every write: the receiver's karma must grow by exactly the fixed
 * amount in the same commit as the ledger entry, the daily total may not pass the
 * cap, and a ledger entry can never be written twice because its ID is built from
 * the reason, the item and the actor.
 */
@Singleton
class KarmaAwarder @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    /** Batch variant; reads happen before the writes are staged on [batch]. */
    suspend fun award(
        batch: WriteBatch,
        receiverId: String,
        collegeId: String,
        reason: KarmaReason,
        refType: String,
        refId: String
    ): Boolean {
        val actorId = auth.currentUser?.uid.orEmpty()
        if (!canAward(actorId, receiverId, collegeId)) return false

        val entryReference = ledger.document(KarmaPolicy.entryId(reason, refId, actorId))
        if (entryReference.get().awaitResult().exists()) return false

        val receiverReference = users.document(receiverId)
        val receiver = receiverReference.get().awaitResult()
        if (!receiver.exists()) return false
        val karma = receiver.getLong("karma") ?: 0L

        val day = KarmaPolicy.dayKey()
        val dailyReference = dailyReference(receiverId, day)
        val daily = dailyReference.get().awaitResult()
        val count = daily.getLong("count") ?: 0L
        val total = daily.getLong("total") ?: 0L
        // The cap is enforced here; rules cannot name today's daily document.
        if (total + reason.amount > KarmaPolicy.DAILY_CAP) return false

        batch.set(entryReference, entryData(reason, refType, refId, actorId, receiverId, collegeId))
        batch.set(
            dailyReference,
            dailyData(receiverId, collegeId, day, count + 1, total + reason.amount)
        )
        batch.update(receiverReference, "karma", karma + reason.amount)
        return true
    }

    /** Transaction variant; every read goes through the transaction. */
    fun award(
        transaction: Transaction,
        receiverId: String,
        collegeId: String,
        reason: KarmaReason,
        refType: String,
        refId: String
    ): Boolean {
        val actorId = auth.currentUser?.uid.orEmpty()
        if (!canAward(actorId, receiverId, collegeId)) return false

        val entryReference = ledger.document(KarmaPolicy.entryId(reason, refId, actorId))
        if (transaction.get(entryReference).exists()) return false

        val receiverReference = users.document(receiverId)
        val receiver = transaction.get(receiverReference)
        if (!receiver.exists()) return false
        val karma = receiver.getLong("karma") ?: 0L

        val day = KarmaPolicy.dayKey()
        val dailyReference = dailyReference(receiverId, day)
        val daily = transaction.get(dailyReference)
        val count = daily.getLong("count") ?: 0L
        val total = daily.getLong("total") ?: 0L
        if (total + reason.amount > KarmaPolicy.DAILY_CAP) return false

        transaction.set(
            entryReference,
            entryData(reason, refType, refId, actorId, receiverId, collegeId)
        )
        transaction.set(
            dailyReference,
            dailyData(receiverId, collegeId, day, count + 1, total + reason.amount)
        )
        transaction.update(receiverReference, "karma", karma + reason.amount)
        return true
    }

    private fun canAward(actorId: String, receiverId: String, collegeId: String): Boolean =
        actorId.isNotBlank() &&
            receiverId.isNotBlank() &&
            collegeId.isNotBlank() &&
            actorId != receiverId

    // The same day key names the document and is stored on it, so the rule can
    // match the ID even around midnight.
    private fun dailyReference(receiverId: String, day: String): DocumentReference =
        firestore.collection(DAILY).document("${receiverId}_$day")

    private fun dailyData(
        receiverId: String,
        collegeId: String,
        day: String,
        count: Long,
        total: Long
    ): Map<String, Any> = mapOf(
        "userId" to receiverId,
        "collegeId" to collegeId,
        "date" to day,
        "count" to count,
        "total" to total,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun entryData(
        reason: KarmaReason,
        refType: String,
        refId: String,
        actorId: String,
        receiverId: String,
        collegeId: String
    ): Map<String, Any> = mapOf(
        "userId" to receiverId,
        "collegeId" to collegeId,
        "delta" to reason.amount,
        "reason" to reason.wireValue,
        "refType" to refType,
        "refId" to refId,
        "actorId" to actorId,
        "createdAt" to FieldValue.serverTimestamp()
    )

    private val ledger = firestore.collection(LEDGER)
    private val users = firestore.collection(USERS)

    private companion object {
        const val LEDGER = "karmaLedger"
        const val DAILY = "karmaDaily"
        const val USERS = "users"
    }
}
