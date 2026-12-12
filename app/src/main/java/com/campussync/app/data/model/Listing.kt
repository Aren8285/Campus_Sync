package com.campussync.app.data.model

/** What a listing is for. */
enum class ListingCategory(val wireValue: String, val label: String) {
    Books("books", "Books"),
    Furniture("furniture", "Furniture"),
    Electronics("electronics", "Electronics"),
    Clothing("clothing", "Clothing"),
    Stationery("stationery", "Stationery"),
    Other("other", "Other");

    companion object {
        fun fromWire(value: String?): ListingCategory =
            entries.firstOrNull { it.wireValue == value } ?: Other
    }
}

/** How the seller wants to hand the item over. */
enum class DealType(val wireValue: String, val label: String) {
    Sell("sell", "Sell"),
    Free("free", "Free"),
    Exchange("exchange", "Exchange");

    companion object {
        fun fromWire(value: String?): DealType =
            entries.firstOrNull { it.wireValue == value } ?: Sell
    }
}

/** The item's condition. */
enum class ListingCondition(val wireValue: String, val label: String) {
    New("new", "New"),
    LikeNew("like_new", "Like new"),
    Good("good", "Good"),
    Fair("fair", "Fair");

    companion object {
        fun fromWire(value: String?): ListingCondition =
            entries.firstOrNull { it.wireValue == value } ?: Good
    }
}

/** Where a listing stands. Rules allow only these three values. */
enum class ListingStatus(val wireValue: String, val label: String) {
    Available("available", "Available"),
    Reserved("reserved", "Reserved"),
    Sold("sold", "Sold");

    companion object {
        fun fromWire(value: String?): ListingStatus =
            entries.firstOrNull { it.wireValue == value } ?: Available
    }
}

/**
 * One marketplace listing. The app only connects students; it never handles
 * payment or delivery.
 *
 * Firestore path: /listings/{listingId}
 */
data class Listing(
    val id: String = "",
    val collegeId: String = "",
    val sellerId: String = "",
    val sellerName: String = "",
    val sellerUsername: String = "",
    val title: String = "",
    val description: String = "",
    val category: ListingCategory = ListingCategory.Other,
    val dealType: DealType = DealType.Sell,
    val price: Long = 0L,
    val condition: ListingCondition = ListingCondition.Good,
    val imageUrls: List<String> = emptyList(),
    val pickupLocation: String = "",
    val status: ListingStatus = ListingStatus.Available,
    /** Set by the seller when the item is sold, so that buyer can rate them. */
    val buyerId: String? = null,
    val wishlistCount: Long = 0L,
    val reportCount: Long = 0L,
    val createdAt: Long? = null,
    val expiresAt: Long? = null
) {
    /** Expired listings stay in the database but leave every list and screen. */
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean =
        expiresAt != null && expiresAt <= now

    /** True when the renewal button should be offered. */
    fun isExpiringSoon(now: Long = System.currentTimeMillis()): Boolean {
        val expiry = expiresAt ?: return false
        return expiry - now <= RENEW_WINDOW_MS
    }

    companion object {
        const val EXPIRY_DAYS = 60
        const val RENEW_WINDOW_DAYS = 7
        const val RENEW_WINDOW_MS = RENEW_WINDOW_DAYS * 24L * 60L * 60L * 1000L
    }
}

/** What the create/edit listing form collects. */
data class ListingDraft(
    val title: String,
    val description: String,
    val category: ListingCategory,
    val dealType: DealType,
    val price: String,
    val condition: ListingCondition,
    val pickupLocation: String,
    val imageUrls: List<String>
)

/** One saved listing. Firestore path: /users/{uid}/wishlist/{listingId} */
data class WishlistItem(
    val listingId: String = "",
    val title: String = "",
    val createdAt: Long? = null
)

/**
 * A seller's rating aggregate. Kept outside /users so only the review path
 * writes it.
 *
 * Firestore path: /sellerStats/{sellerId}
 */
data class SellerStats(
    val sellerId: String = "",
    val collegeId: String = "",
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L
) {
    val averageRating: Double
        get() = if (ratingCount > 0L) ratingSum.toDouble() / ratingCount else 0.0
}

/**
 * One buyer's review of a seller for a sold listing. The document ID is
 * `{listingId}_{buyerId}`, so a buyer reviews each listing once.
 *
 * Firestore path: /sellerReviews/{listingId}_{buyerId}
 */
data class SellerReview(
    val id: String = "",
    val sellerId: String = "",
    val buyerId: String = "",
    val listingId: String = "",
    val value: Int = 0,
    val comment: String = "",
    val createdAt: Long? = null
)
