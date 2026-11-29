package com.campussync.app.core.karma

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Every way a student can earn karma, with the fixed amount that goes with it.
 *
 * The amounts here are mirrored in `firestore.rules`; change both together.
 */
enum class KarmaReason(val wireValue: String, val amount: Long, val label: String) {
    AnswerAccepted("answer_accepted", 10L, "Your answer was accepted"),
    DoubtAnswerUpvote("doubt_answer_upvote", 1L, "Someone upvoted your answer"),
    ResourceUpvote("resource_upvote", 1L, "Someone upvoted your resource"),
    TutorSessionCompleted("tutor_session_completed", 5L, "You completed a tutoring session"),
    PartnerAccepted("partner_accepted", 2L, "Your partner request was accepted"),
    SellerReview("seller_review", 2L, "A buyer reviewed you");

    companion object {
        fun fromWire(value: String?): KarmaReason? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/** Cosmetic profile flairs, unlocked by karma. No karma is spent. */
enum class KarmaFlair(val wireValue: String, val label: String, val minKarma: Long) {
    EarlyBird("early_bird", "Early Bird", 25L),
    NightOwl("night_owl", "Night Owl", 50L),
    Bookworm("bookworm", "Bookworm", 100L),
    CodeMonkey("code_monkey", "Code Monkey", 200L);

    companion object {
        fun fromWire(value: String?): KarmaFlair? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/** The level title shown next to a student's karma. */
enum class KarmaLevel(val title: String, val minKarma: Long, val nextLevelAt: Long?) {
    Newbie("Newbie", 0L, 25L),
    Helper("Helper", 25L, 100L),
    Contributor("Contributor", 100L, 250L),
    Mentor("Mentor", 250L, 500L),
    Legend("Legend", 500L, null)
}

fun karmaLevelFor(karma: Long): KarmaLevel =
    KarmaLevel.entries.last { karma >= it.minKarma }

/** 0..1 toward the next level, or null at Legend. */
fun karmaLevelProgress(karma: Long): Float? {
    val level = karmaLevelFor(karma)
    val next = level.nextLevelAt ?: return null
    val span = (next - level.minKarma).toFloat()
    return ((karma - level.minKarma).toFloat() / span).coerceIn(0f, 1f)
}

object KarmaPolicy {
    /** Maximum karma one student can receive in a single day. */
    const val DAILY_CAP = 30L

    /** Only these increases are mirrored in the rules. */
    val DAILY_AMOUNTS = setOf(1L, 2L, 5L, 10L)

    /** Deterministic ledger ID, so the same action can never award twice. */
    fun entryId(reason: KarmaReason, refId: String, actorId: String): String =
        "${reason.wireValue}_${refId}_$actorId"

    fun dayKey(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))

    /** `/karmaDaily/{receiverId}_{yyyyMMdd}` */
    fun dailyId(receiverId: String, now: Long = System.currentTimeMillis()): String =
        "${receiverId}_${dayKey(now)}"
}
