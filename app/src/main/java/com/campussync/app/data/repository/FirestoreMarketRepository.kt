package com.campussync.app.data.repository

import com.campussync.app.core.util.isCampusImage
import com.campussync.app.core.karma.KarmaReason
import com.campussync.app.core.util.UsernameValidator
import com.campussync.app.data.model.AppException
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
import com.campussync.app.domain.repository.ListingCursor
import com.campussync.app.domain.repository.ListingFilter
import com.campussync.app.domain.repository.ListingPage
import com.campussync.app.domain.repository.ListingSort
import com.campussync.app.domain.repository.MarketRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class FirestoreMarketRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val karmaAwarder: KarmaAwarder
) : MarketRepository {

    private val listings = firestore.collection(LISTINGS)
    private val sellerStats = firestore.collection(SELLER_STATS)
    private val sellerReviews = firestore.collection(SELLER_REVIEWS)
    private val users = firestore.collection(USERS)
    private val usernames = firestore.collection(USERNAMES)

    private var cachedCollege: Pair<String, String>? = null

    override suspend fun getListings(
        search: String,
        hideSold: Boolean,
        filter: ListingFilter?,
        sort: ListingSort,
        cursor: ListingCursor?,
        pageSize: Int
    ): ListingPage {
        val uid = requireUid()
        val collegeId = collegeIdOf(uid)

        try {
            // Sold items are just another status value, so hiding and showing them
            // use the same indexes.
            val statuses = if (hideSold) {
                listOf(
                    ListingStatus.Available.wireValue,
                    ListingStatus.Reserved.wireValue
                )
            } else {
                ListingStatus.entries.map { it.wireValue }
            }

            var query: Query = listings
                .whereEqualTo("collegeId", collegeId)
                .whereIn("status", statuses)

            val term = search.trim()
            if (term.isNotEmpty()) {
                // Search replaces filters and sort with a title-prefix range.
                query = query
                    .orderBy("title")
                    .startAt(term)
                    .endAt(term + PREFIX_END)
            } else {
                query = when (filter) {
                    is ListingFilter.Category ->
                        query.whereEqualTo("category", filter.value.wireValue)

                    is ListingFilter.DealTypeFilter ->
                        query.whereEqualTo("dealType", filter.value.wireValue)

                    is ListingFilter.ConditionFilter ->
                        query.whereEqualTo("condition", filter.value.wireValue)

                    null -> query
                }

                query = when (sort) {
                    ListingSort.New -> query.orderBy("createdAt", Query.Direction.DESCENDING)
                    ListingSort.PriceLow -> query
                        .orderBy("price", Query.Direction.ASCENDING)
                        .orderBy("createdAt", Query.Direction.DESCENDING)
                }

                if (cursor != null) {
                    query = when (sort) {
                        ListingSort.New ->
                            query.startAfter(Timestamp(Date(cursor.createdAt)))

                        ListingSort.PriceLow -> query.startAfter(
                            cursor.price,
                            Timestamp(Date(cursor.createdAt))
                        )
                    }
                }
            }

            val page = query.limit(pageSize.toLong()).get().awaitResult()
            val raw = page.documents.mapNotNull { it.toListing() }
            val last = raw.lastOrNull()
            val nextCursor = if (term.isEmpty() && raw.size >= pageSize && last != null) {
                ListingCursor(createdAt = last.createdAt ?: 0L, price = last.price)
            } else {
                null
            }

            return ListingPage(listings = raw, nextCursor = nextCursor)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load the listings.")
        }
    }

    override suspend fun getListing(listingId: String): Listing? {
        requireUid()

        return try {
            listings.document(listingId).get().awaitResult().toListing()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this listing.")
        }
    }

    override suspend fun createListing(seller: UserProfile, draft: ListingDraft): String {
        val uid = requireUid()
        if (seller.uid != uid) throw AppException("Your profile doesn't match this account. Please log in again.")
        val collegeId = collegeIdOf(uid)
        val clean = validate(draft)

        val reference = listings.document()
        val statsReference = sellerStats.document(uid)

        try {
            // A transaction prevents two simultaneous first listings from
            // recreating the rating record or overwriting an existing rating.
            firestore.runTransaction { transaction ->
                val hasStats = transaction.get(statsReference).exists()
                transaction.set(
                    reference,
                    mapOf(
                        "collegeId" to collegeId,
                        "sellerId" to uid,
                        "sellerName" to seller.name,
                        "sellerUsername" to seller.username,
                        "title" to clean.title,
                        "description" to clean.description,
                        "category" to clean.category.wireValue,
                        "dealType" to clean.dealType.wireValue,
                        "price" to priceValue(clean),
                        "condition" to clean.condition.wireValue,
                        "imageUrls" to clean.imageUrls,
                        "pickupLocation" to clean.pickupLocation,
                        "status" to ListingStatus.Available.wireValue,
                        "wishlistCount" to 0L,
                        "reportCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "expiresAt" to Timestamp(
                            Date(System.currentTimeMillis() + EXPIRY_MS)
                        )
                    )
                )

                if (!hasStats) {
                    transaction.set(
                        statsReference,
                        mapOf(
                            "collegeId" to collegeId,
                            "ratingSum" to 0L,
                            "ratingCount" to 0L
                        )
                    )
                }

            }.awaitResult()
            return reference.id
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't post this listing.")
        }
    }

    override suspend fun updateListing(listingId: String, draft: ListingDraft) {
        requireUid()
        val clean = validate(draft)

        try {
            listings.document(listingId).update(
                mapOf(
                    "title" to clean.title,
                    "description" to clean.description,
                    "category" to clean.category.wireValue,
                    "dealType" to clean.dealType.wireValue,
                    "price" to priceValue(clean),
                    "condition" to clean.condition.wireValue,
                    "imageUrls" to clean.imageUrls,
                    "pickupLocation" to clean.pickupLocation
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't save this listing.")
        }
    }

    override suspend fun deleteListing(listingId: String) {
        requireUid()

        try {
            listings.document(listingId).delete().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't delete this listing.")
        }
    }

    override suspend fun setStatus(
        listingId: String,
        status: ListingStatus,
        buyer: UserProfile?
    ) {
        requireUid()

        try {
            listings.document(listingId).update(
                mapOf(
                    "status" to status.wireValue,
                    "buyerId" to buyer?.uid
                )
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't update this listing.")
        }
    }

    override suspend fun renewListing(listingId: String) {
        requireUid()

        try {
            listings.document(listingId).update(
                "expiresAt",
                Timestamp(Date(System.currentTimeMillis() + EXPIRY_MS))
            ).awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't renew this listing.")
        }
    }

    override suspend fun setWishlisted(listingId: String, wishlisted: Boolean) {
        val uid = requireUid()

        try {
            val listingReference = listings.document(listingId)
            val wishlistReference = users.document(uid)
                .collection(WISHLIST)
                .document(listingId)

            val batch = firestore.batch()
            if (wishlisted) {
                val listing = listingReference.get().awaitResult().toListing()
                    ?: throw AppException("This listing is no longer available.")
                batch.set(
                    wishlistReference,
                    mapOf(
                        "listingId" to listingId,
                        "title" to listing.title,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    listingReference,
                    "wishlistCount",
                    FieldValue.increment(1)
                )
            } else {
                batch.delete(wishlistReference)
                batch.update(
                    listingReference,
                    "wishlistCount",
                    FieldValue.increment(-1)
                )
            }
            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (error is AppException) throw error
            throw error.toFirestoreException("We couldn't update your wishlist.")
        }
    }

    override suspend fun getWishlist(): List<WishlistItem> {
        val uid = requireUid()

        try {
            return users.document(uid)
                .collection(WISHLIST)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(WISHLIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { snapshot ->
                    if (!snapshot.exists()) return@mapNotNull null
                    WishlistItem(
                        listingId = snapshot.getString("listingId") ?: snapshot.id,
                        title = snapshot.getString("title").orEmpty(),
                        createdAt = snapshot.getTimestamp("createdAt")?.toDate()?.time
                    )
                }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your wishlist.")
        }
    }

    override suspend fun isWishlisted(listingId: String): Boolean {
        val uid = requireUid()

        return try {
            users.document(uid)
                .collection(WISHLIST)
                .document(listingId)
                .get()
                .awaitResult()
                .exists()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't check your wishlist.")
        }
    }

    override suspend fun getMyListings(): List<Listing> {
        val uid = requireUid()

        try {
            return listings
                .whereEqualTo("sellerId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MY_LIST_LIMIT.toLong())
                .get()
                .awaitResult()
                .documents
                .mapNotNull { it.toListing() }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your listings.")
        }
    }

    override suspend fun getSellerStats(sellerId: String): SellerStats? {
        requireUid()

        return try {
            val snapshot = sellerStats.document(sellerId).get().awaitResult()
            if (!snapshot.exists()) return null

            SellerStats(
                sellerId = snapshot.id,
                collegeId = snapshot.getString("collegeId").orEmpty(),
                ratingSum = snapshot.getLong("ratingSum") ?: 0L,
                ratingCount = snapshot.getLong("ratingCount") ?: 0L
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this seller's rating.")
        }
    }

    override suspend fun getMyReview(listingId: String): SellerReview? {
        val uid = requireUid()

        return try {
            val snapshot = sellerReviews.document(reviewId(listingId, uid)).get()
                .awaitResult()
            if (!snapshot.exists()) return null

            SellerReview(
                id = snapshot.id,
                sellerId = snapshot.getString("sellerId").orEmpty(),
                buyerId = snapshot.getString("buyerId").orEmpty(),
                listingId = snapshot.getString("listingId").orEmpty(),
                value = (snapshot.getLong("value") ?: 0L).toInt(),
                comment = snapshot.getString("comment").orEmpty(),
                createdAt = snapshot.getTimestamp("createdAt")?.toDate()?.time
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load this review.")
        }
    }

    override suspend fun rateSeller(listing: Listing, value: Int, comment: String) {
        val uid = requireUid()
        if (value !in MIN_RATING..MAX_RATING) {
            throw AppException("Ratings go from 1 to 5 stars.")
        }

        val trimmed = comment.trim()
        if (trimmed.length > MAX_COMMENT) {
            throw AppException("Comments can be up to $MAX_COMMENT characters.")
        }

        try {
            val batch = firestore.batch()
            batch.set(
                sellerReviews.document(reviewId(listing.id, uid)),
                mapOf(
                    "sellerId" to listing.sellerId,
                    "buyerId" to uid,
                    "listingId" to listing.id,
                    "value" to value.toLong(),
                    "comment" to trimmed,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                sellerStats.document(listing.sellerId),
                mapOf(
                    "ratingSum" to FieldValue.increment(value.toLong()),
                    "ratingCount" to FieldValue.increment(1)
                )
            )

            // A reviewed sale pays the seller a little karma.
            karmaAwarder.award(
                batch = batch,
                receiverId = listing.sellerId,
                collegeId = listing.collegeId,
                reason = KarmaReason.SellerReview,
                refType = "listing",
                refId = listing.id
            )

            batch.commit().awaitCompletion()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't save your review.")
        }
    }

    override suspend fun findStudentByUsername(username: String): UserProfile? {
        requireUid()
        val normalized = UsernameValidator.normalize(username)
        if (normalized.isBlank()) return null

        return try {
            val entry = usernames.document(normalized).get().awaitResult()
            val uid = entry.getString("uid")
            if (!entry.exists() || uid.isNullOrBlank()) return null

            users.document(uid).get().awaitResult().toUserProfile()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't look up that username.")
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw AppException("You're signed out. Please log in again.")

    private suspend fun collegeIdOf(uid: String): String {
        cachedCollege?.let { (cachedUid, collegeId) ->
            if (cachedUid == uid) return collegeId
        }

        val snapshot = try {
            users.document(uid).get().awaitResult()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            throw error.toFirestoreException("We couldn't load your college.")
        }

        val collegeId = snapshot.getString("collegeId").orEmpty()
        if (collegeId.isBlank()) {
            throw AppException("Finish your profile before opening the market.")
        }

        cachedCollege = uid to collegeId
        return collegeId
    }

    private fun validate(draft: ListingDraft): ListingDraft {
        val title = draft.title.trim()
        if (title.isBlank()) throw AppException("Give your listing a title.")
        if (title.length > MAX_TITLE) {
            throw AppException("Titles can be up to $MAX_TITLE characters.")
        }

        val description = draft.description.trim()
        if (description.length > MAX_DESCRIPTION) {
            throw AppException("Descriptions can be up to $MAX_DESCRIPTION characters.")
        }

        val pickup = draft.pickupLocation.trim()
        if (pickup.length > MAX_PICKUP) {
            throw AppException("Pickup locations can be up to $MAX_PICKUP characters.")
        }

        // Free and Exchange always store zero; Sell must be above zero.
        priceValue(draft)

        return draft.copy(
            title = title,
            description = description,
            pickupLocation = pickup,
            imageUrls = cleanImages(draft.imageUrls)
        )
    }

    private fun priceValue(draft: ListingDraft): Long =
        if (draft.dealType == DealType.Sell) parsePrice(draft.price) else 0L

    private fun parsePrice(raw: String): Long {
        val value = raw.trim().replace(",", "").toLongOrNull()
            ?: throw AppException("Enter the price as a whole number.")
        if (value <= 0) {
            throw AppException("Set a price above zero, or choose Free or Exchange.")
        }
        if (value > MAX_PRICE) {
            throw AppException("That price is too high.")
        }
        return value
    }

    private fun cleanImages(urls: List<String>): List<String> {
        val links = urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (links.size > MAX_IMAGES) {
            throw AppException("Use at most $MAX_IMAGES photos.")
        }
        if (links.any { !isCampusImage(it) }) {
            throw AppException("Choose a photo or enter a valid HTTPS image link.")
        }
        return links
    }

    private fun reviewId(listingId: String, buyerId: String): String = "${listingId}_$buyerId"

    private fun DocumentSnapshot.toListing(): Listing? {
        if (!exists()) return null

        return Listing(
            id = id,
            collegeId = getString("collegeId").orEmpty(),
            sellerId = getString("sellerId").orEmpty(),
            sellerName = getString("sellerName").orEmpty(),
            sellerUsername = getString("sellerUsername").orEmpty(),
            title = getString("title").orEmpty(),
            description = getString("description").orEmpty(),
            category = ListingCategory.fromWire(getString("category")),
            dealType = DealType.fromWire(getString("dealType")),
            price = getLong("price") ?: 0L,
            condition = ListingCondition.fromWire(getString("condition")),
            imageUrls = (get("imageUrls") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty(),
            pickupLocation = getString("pickupLocation").orEmpty(),
            status = ListingStatus.fromWire(getString("status")),
            buyerId = getString("buyerId"),
            wishlistCount = getLong("wishlistCount") ?: 0L,
            reportCount = getLong("reportCount") ?: 0L,
            createdAt = getTimestamp("createdAt")?.toDate()?.time,
            expiresAt = getTimestamp("expiresAt")?.toDate()?.time
        )
    }

    private companion object {
        const val LISTINGS = "listings"
        const val SELLER_STATS = "sellerStats"
        const val SELLER_REVIEWS = "sellerReviews"
        const val USERS = "users"
        const val USERNAMES = "usernames"
        const val WISHLIST = "wishlist"
        const val PREFIX_END = "\uf8ff"
        const val MAX_TITLE = MarketRepository.MAX_TITLE
        const val MAX_DESCRIPTION = MarketRepository.MAX_DESCRIPTION
        const val MAX_PICKUP = MarketRepository.MAX_PICKUP
        const val MAX_IMAGES = MarketRepository.MAX_IMAGES
        const val MAX_IMAGE_LINK = MarketRepository.MAX_IMAGE_LINK
        const val MAX_COMMENT = MarketRepository.MAX_COMMENT
        const val MAX_PRICE = MarketRepository.MAX_PRICE
        const val MY_LIST_LIMIT = MarketRepository.MY_LIST_LIMIT
        const val WISHLIST_LIMIT = MarketRepository.WISHLIST_LIMIT
        const val MIN_RATING = 1
        const val MAX_RATING = 5
        const val EXPIRY_MS = Listing.EXPIRY_DAYS * 24L * 60L * 60L * 1000L
    }
}
