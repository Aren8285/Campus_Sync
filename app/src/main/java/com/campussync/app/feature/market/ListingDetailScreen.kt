package com.campussync.app.feature.market

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.core.ui.components.ReportDialog
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.DealType
import com.campussync.app.data.model.Listing
import com.campussync.app.data.model.ListingStatus
import com.campussync.app.data.model.ReportReason
import com.campussync.app.data.model.ReportTarget
import com.campussync.app.data.model.SellerReview
import com.campussync.app.data.model.SellerStats
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ChatRepository
import com.campussync.app.domain.repository.MarketRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ListingDetailContent(
    val listing: Listing,
    val profile: UserProfile,
    val sellerStats: SellerStats?,
    val myReview: SellerReview?,
    val wishlisted: Boolean
) {
    val isSeller: Boolean get() = profile.uid.isNotEmpty() && listing.sellerId == profile.uid

    val isBuyer: Boolean get() = profile.uid.isNotEmpty() && listing.buyerId == profile.uid

    val expired: Boolean get() = listing.isExpired()

    val canRenew: Boolean get() = isSeller && listing.isExpiringSoon()
}

@HiltViewModel
class ListingDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val marketRepository: MarketRepository,
    private val safetyRepository: SafetyRepository,
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val listingId: String =
        savedStateHandle.get<String>(Routes.ListingIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<ListingDetailContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<ListingDetailContent>> = _uiState.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private val _chatId = MutableStateFlow<String?>(null)
    val chatId: StateFlow<String?> = _chatId.asStateFlow()

    private var profile: UserProfile? = null

    init {
        load()
    }

    fun load() {
        if (listingId.isBlank()) {
            _uiState.value = UiState.Error("This listing link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening the market.")
                profile = loaded
                fetch(takesLoading = true)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this listing."
                )
            }
        }
    }

    fun toggleWishlist() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                marketRepository.setWishlisted(content.listing.id, !content.wishlisted)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update your wishlist."
            } finally {
                _busy.value = false
            }
        }
    }

    fun messageSeller() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value || content.isSeller) return
        _busy.value = true

        viewModelScope.launch {
            try {
                val seller = userRepository.getUser(content.listing.sellerId)
                    ?: throw AppException("This seller could not be found.")
                val id = chatRepository.openDirectChat(seller)
                _chatId.value = id
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't start this chat."
            } finally {
                _busy.value = false
            }
        }
    }

    fun setStatus(status: ListingStatus, buyerUsername: String = "") {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        if (content.listing.sellerId != (profile?.uid ?: return)) return
        _busy.value = true

        viewModelScope.launch {
            try {
                val buyer = if (status == ListingStatus.Sold && buyerUsername.isNotBlank()) {
                    marketRepository.findStudentByUsername(buyerUsername)
                        ?: throw AppException("No student in your college has that username.")
                } else {
                    null
                }

                marketRepository.setStatus(content.listing.id, status, buyer)
                _message.value = "Listing marked ${status.label.lowercase()}."
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update this listing."
            } finally {
                _busy.value = false
            }
        }
    }

    fun renew() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                marketRepository.renewListing(content.listing.id)
                _message.value = "Listing renewed for 60 days."
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't renew this listing."
            } finally {
                _busy.value = false
            }
        }
    }

    fun delete() {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                marketRepository.deleteListing(listingId)
                _deleted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this listing."
            } finally {
                _busy.value = false
            }
        }
    }

    fun rateSeller(value: Int, comment: String) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                marketRepository.rateSeller(content.listing, value, comment)
                _message.value = "Thanks for the review."
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your review."
            } finally {
                _busy.value = false
            }
        }
    }

    fun report(reason: ReportReason, details: String) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                safetyRepository.report(
                    target = ReportTarget.Listing,
                    targetId = content.listing.id,
                    reportedUserId = content.listing.sellerId,
                    reason = reason,
                    details = details
                )
                _message.value = "Thanks. Your report was sent."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't send your report."
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun clearChatId() {
        _chatId.value = null
    }

    private suspend fun fetch(takesLoading: Boolean) {
        val currentProfile = profile ?: return
        if (takesLoading) _uiState.value = UiState.Loading

        try {
            val listing = marketRepository.getListing(listingId)
                ?: throw AppException("This listing is no longer available.")

            val stats = marketRepository.getSellerStats(listing.sellerId)
            val wishlisted = marketRepository.isWishlisted(listing.id)
            val review = if (listing.status == ListingStatus.Sold &&
                listing.buyerId == currentProfile.uid
            ) {
                marketRepository.getMyReview(listing.id)
            } else {
                null
            }

            _uiState.value = UiState.Success(
                ListingDetailContent(
                    listing = listing,
                    profile = currentProfile,
                    sellerStats = stats,
                    myReview = review,
                    wishlisted = wishlisted
                )
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (takesLoading) {
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this listing."
                )
            } else {
                _message.value = error.message ?: "We couldn't refresh this listing."
            }
        }
    }
}

@Composable
fun ListingDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenChat: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ListingDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val chatId by viewModel.chatId.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var reportOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showBuyerDialog by remember { mutableStateOf(false) }
    var showRateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(deleted) {
        if (deleted) onBack()
    }

    val content = (state as? UiState.Success)?.data
    LaunchedEffect(chatId, content?.listing?.title) {
        val id = chatId
        val title = content?.listing?.title
        if (id != null && title != null) {
            viewModel.clearChatId()
            onOpenChat(id, "About: $title")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "Listing", onBack = onBack)

            when (val detailState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading this listing..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = detailState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> ListingContent(
                    content = detailState.data,
                    busy = busy,
                    onToggleWishlist = viewModel::toggleWishlist,
                    onOpenProfile = onOpenProfile,
                    onReport = { reportOpen = true },
                    onEdit = { onEdit(detailState.data.listing.id) },
                    onMessageSeller = viewModel::messageSeller,
                    onSetStatus = viewModel::setStatus,
                    onRenew = viewModel::renew,
                    onDelete = { confirmDelete = true },
                    onMarkSold = { showBuyerDialog = true },
                    onRate = { showRateDialog = true }
                )
            }
        }
    }

    if (reportOpen) {
        ReportDialog(
            title = "Report listing",
            onDismiss = { reportOpen = false },
            onSubmit = { reason, details ->
                viewModel.report(reason, details)
                reportOpen = false
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = "Delete this listing?") },
            text = { Text(text = "It will disappear from the market for everyone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.delete()
                    }
                ) {
                    Text(text = "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }

    if (showBuyerDialog) {
        var buyerUsername by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showBuyerDialog = false },
            title = { Text(text = "Mark as sold") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Optionally name the buyer by username so they can " +
                            "rate you. Leave it empty to skip.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = buyerUsername,
                        onValueChange = { buyerUsername = it },
                        label = { Text(text = "Buyer username (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBuyerDialog = false
                        viewModel.setStatus(ListingStatus.Sold, buyerUsername)
                    }
                ) {
                    Text(text = "Mark sold")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBuyerDialog = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }

    if (showRateDialog && content != null) {
        RateSellerDialog(
            sellerName = content.listing.sellerName.ifBlank { "the seller" },
            onDismiss = { showRateDialog = false },
            onSubmit = { value, comment ->
                showRateDialog = false
                viewModel.rateSeller(value, comment)
            }
        )
    }
}

@Composable
private fun ListingContent(
    content: ListingDetailContent,
    busy: Boolean,
    onToggleWishlist: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onReport: () -> Unit,
    onEdit: () -> Unit,
    onMessageSeller: () -> Unit,
    onSetStatus: (ListingStatus, String) -> Unit,
    onRenew: () -> Unit,
    onDelete: () -> Unit,
    onMarkSold: () -> Unit,
    onRate: () -> Unit
) {
    val listing = content.listing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (listing.imageUrls.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listing.imageUrls.take(4).forEach { url ->
                    RemoteImage(
                        url = url,
                        contentDescription = listing.title,
                        maxDimension = 600,
                        modifier = Modifier.size(92.dp)
                    )
                }
            }
        }

        Text(
            text = listing.title.ifBlank { "Listing" },
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            text = listingPriceLabel(listing),
            style = MaterialTheme.typography.headlineSmall
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TagChip(text = listing.status.label)
            TagChip(text = listing.condition.label)
            TagChip(text = listing.category.label)
            if (listing.dealType == DealType.Exchange) {
                TagChip(text = "Exchange")
            }
        }

        if (content.expired) {
            Text(
                text = "This listing expired. Ask the seller before you plan a pickup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (listing.description.isNotBlank()) {
            Text(text = listing.description, style = MaterialTheme.typography.bodyMedium)
        }

        if (listing.pickupLocation.isNotBlank()) {
            Text(
                text = "Pickup: ${listing.pickupLocation}",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Text(
            text = "Listed ${formatRelativeTime(listing.createdAt)} · " +
                "${listing.wishlistCount} wishlisted",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenProfile(listing.sellerId) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = listing.sellerName.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "@${listing.sellerUsername.ifBlank { "student" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = sellerRatingLabel(content.sellerStats),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Stay safe: meet in public campus places, inspect the item " +
                    "first, and don't pay in advance. Campus Sync only connects " +
                    "students; it handles no payment.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onToggleWishlist, enabled = !busy) {
                Icon(
                    imageVector = if (content.wishlisted) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Outlined.FavoriteBorder
                    },
                    contentDescription = if (content.wishlisted) {
                        "Remove from wishlist"
                    } else {
                        "Add to wishlist"
                    }
                )
            }

            TextButton(onClick = onReport) {
                Text(text = "Report")
            }
        }

        if (!content.isSeller && listing.status != ListingStatus.Sold) {
            OutlinedButton(
                onClick = onMessageSeller,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Chat with seller")
            }
        }

        if (content.isSeller) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(text = "Your listing", style = MaterialTheme.typography.titleSmall)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, enabled = !busy) {
                    Text(text = "Edit")
                }
                if (listing.status != ListingStatus.Available) {
                    OutlinedButton(
                        onClick = { onSetStatus(ListingStatus.Available, "") },
                        enabled = !busy
                    ) {
                        Text(text = "Mark available")
                    }
                }
                if (listing.status != ListingStatus.Reserved) {
                    OutlinedButton(
                        onClick = { onSetStatus(ListingStatus.Reserved, "") },
                        enabled = !busy
                    ) {
                        Text(text = "Mark reserved")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (listing.status != ListingStatus.Sold) {
                    Button(onClick = onMarkSold, enabled = !busy) {
                        Text(text = "Mark sold")
                    }
                }
                if (content.canRenew) {
                    OutlinedButton(onClick = onRenew, enabled = !busy) {
                        Text(text = "Renew for 60 days")
                    }
                }
                TextButton(onClick = onDelete, enabled = !busy) {
                    Text(text = "Delete")
                }
            }

            if (listing.status == ListingStatus.Sold) {
                Text(
                    text = if (listing.buyerId == null) {
                        "Sold without a named buyer."
                    } else {
                        "Sold. The named buyer can rate you once."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (content.isBuyer) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (content.myReview == null) {
                Button(
                    onClick = onRate,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Rate the seller")
                }
            } else {
                Text(
                    text = "You rated this seller ${content.myReview.value} ★",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** "4.5 ★ (3)" or "No seller rating yet". */
fun sellerRatingLabel(stats: SellerStats?): String {
    if (stats == null || stats.ratingCount <= 0L) return "No seller rating yet"
    val average = String.format(Locale.US, "%.1f", stats.averageRating)
    return "$average ★ (${stats.ratingCount})"
}

@Composable
private fun RateSellerDialog(
    sellerName: String,
    onDismiss: () -> Unit,
    onSubmit: (Int, String) -> Unit
) {
    var rating by remember { mutableStateOf(0) }
    var comment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Rate $sellerName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "How was the deal?",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row {
                    (1..5).forEach { star ->
                        IconButton(onClick = { rating = star }) {
                            Icon(
                                imageVector = if (star <= rating) {
                                    Icons.Filled.Star
                                } else {
                                    Icons.Outlined.StarBorder
                                },
                                contentDescription = "$star stars",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = comment,
                    onValueChange = {
                        if (it.length <= MarketRepository.MAX_COMMENT) comment = it
                    },
                    label = { Text(text = "Comment (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(rating, comment) },
                enabled = rating in 1..5
            ) {
                Text(text = "Send review")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}
