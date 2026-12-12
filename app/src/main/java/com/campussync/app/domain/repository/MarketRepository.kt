package com.campussync.app.domain.repository

import com.campussync.app.data.model.DealType
import com.campussync.app.data.model.Listing
import com.campussync.app.data.model.ListingCategory
import com.campussync.app.data.model.ListingCondition
import com.campussync.app.data.model.ListingDraft
import com.campussync.app.data.model.ListingStatus
import com.campussync.app.data.model.SellerReview
import com.campussync.app.data.model.SellerStats
import com.campussync.app.data.model.UserProfile
import com.campussync.app.data.model.WishlistItem

/** How the browse list is ordered. Search always orders by title. */
enum class ListingSort {
    New,
    PriceLow
}

/** At most one extra filter besides the category chips, to keep indexes few. */
sealed interface ListingFilter {
    data class Category(val value: ListingCategory) : ListingFilter

    data class DealTypeFilter(val value: DealType) : ListingFilter

    data class ConditionFilter(val value: ListingCondition) : ListingFilter
}

/** Next page cursor: New sorts by createdAt, Price sorts by price then createdAt. */
data class ListingCursor(
    val createdAt: Long = 0L,
    val price: Long = 0L
)

data class ListingPage(
    val listings: List<Listing>,
    val nextCursor: ListingCursor?
)

interface MarketRepository {
    /**
     * Same-college listings. [hideSold] keeps only available and reserved ones;
     * search replaces filters and sort with a title-prefix range.
     */
    suspend fun getListings(
        search: String,
        hideSold: Boolean,
        filter: ListingFilter?,
        sort: ListingSort,
        cursor: ListingCursor?,
        pageSize: Int = PAGE_SIZE
    ): ListingPage

    suspend fun getListing(listingId: String): Listing?

    /** Creates the listing and the seller's empty stats document in one batch. */
    suspend fun createListing(seller: UserProfile, draft: ListingDraft): String

    suspend fun updateListing(listingId: String, draft: ListingDraft)

    suspend fun deleteListing(listingId: String)

    /** Seller-only status change; [buyer] may only be set together with sold. */
    suspend fun setStatus(listingId: String, status: ListingStatus, buyer: UserProfile? = null)

    /** Extends expiresAt by 60 days from now. */
    suspend fun renewListing(listingId: String)

    /** Adds or removes the wishlist document and moves wishlistCount in one batch. */
    suspend fun setWishlisted(listingId: String, wishlisted: Boolean)

    suspend fun getWishlist(): List<WishlistItem>

    suspend fun isWishlisted(listingId: String): Boolean

    suspend fun getMyListings(): List<Listing>

    suspend fun getSellerStats(sellerId: String): SellerStats?

    /** The signed-in buyer's review for a sold listing, when one exists. */
    suspend fun getMyReview(listingId: String): SellerReview?

    /** Writes the review and moves the seller's stats in one batch. */
    suspend fun rateSeller(listing: Listing, value: Int, comment: String)

    /** Resolves a username to a same-college classmate, for picking a buyer. */
    suspend fun findStudentByUsername(username: String): UserProfile?

    companion object {
        const val PAGE_SIZE = 10
        const val MY_LIST_LIMIT = 20
        const val WISHLIST_LIMIT = 50
        const val MAX_TITLE = 100
        const val MAX_DESCRIPTION = 1_000
        const val MAX_PICKUP = 100
        const val MAX_IMAGES = 4
        const val MAX_IMAGE_LINK = 500
        const val MAX_COMMENT = 200
        const val MAX_PRICE = 99_999_999L
    }
}
