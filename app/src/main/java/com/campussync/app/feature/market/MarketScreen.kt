package com.campussync.app.feature.market

import com.campussync.app.core.ui.components.AnimatedUiState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.MenuChip
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.DealType
import com.campussync.app.data.model.Listing
import com.campussync.app.data.model.ListingCategory
import com.campussync.app.data.model.ListingCondition
import com.campussync.app.data.model.ListingStatus
import com.campussync.app.domain.repository.ListingCursor
import com.campussync.app.domain.repository.ListingFilter
import com.campussync.app.domain.repository.ListingSort
import com.campussync.app.domain.repository.MarketRepository
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MarketContent(
    val listings: List<Listing>,
    val search: String,
    val hideSold: Boolean,
    val filter: ListingFilter?,
    val sort: ListingSort,
    val hasMore: Boolean,
    val isLoadingMore: Boolean
) {
    val isSearching: Boolean get() = search.isNotBlank()
}

@HiltViewModel
class MarketViewModel @Inject constructor(
    private val marketRepository: MarketRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MarketContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<MarketContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var search = ""
    private var hideSold = true
    private var filter: ListingFilter? = null
    private var sort = ListingSort.New
    private var listings = emptyList<Listing>()
    private var blockedUids: Set<String> = emptySet()
    private var cursor: ListingCursor? = null
    private var hasMore = false
    private var isLoadingMore = false
    private var searchJob: Job? = null
    private var pageJob: Job? = null
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    init {
        load()
    }

    fun load() {
        searchJob?.cancel()
        pageJob?.cancel()
        isLoadingMore = false
        _isRefreshing.value = false
        _uiState.value = UiState.Loading

        searchJob = viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                fetchFirstPage()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the market."
                )
            }
        }
    }

    fun refresh() {
        if (_isRefreshing.value || _uiState.value !is UiState.Success) return
        searchJob?.cancel()
        pageJob?.cancel()
        _isRefreshing.value = true
        searchJob = viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                fetchFirstPage()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh the market."
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun onSearchChange(value: String) {
        if (value == search) return
        search = value
        publish()

        // One query per pause, not one per keystroke.
        searchJob?.cancel()
        pageJob?.cancel()
        searchJob = viewModelScope.launch {
            _isRefreshing.value = true
            try {
                delay(SEARCH_DEBOUNCE_MS)
                fetchFirstPage()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't search the market."
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        search = ""
        load()
    }

    fun setHideSold(value: Boolean) {
        if (value == hideSold) return
        hideSold = value
        load()
    }

    fun setCategory(category: ListingCategory?) {
        val next = category?.let { ListingFilter.Category(it) }
        if (next == filter) return
        filter = next
        load()
    }

    fun setFilter(next: ListingFilter?) {
        if (next == filter) return
        filter = next
        load()
    }

    fun setSort(next: ListingSort) {
        if (next == sort) return
        sort = next
        load()
    }

    fun loadMore() {
        val currentCursor = cursor ?: return
        if (isLoadingMore || _isRefreshing.value || search.isNotBlank()) return

        isLoadingMore = true
        publish()

        pageJob = viewModelScope.launch {
            try {
                val page = marketRepository.getListings(
                    search = search,
                    hideSold = hideSold,
                    filter = filter,
                    sort = sort,
                    cursor = currentCursor
                )
                listings = listings + page.listings
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more listings."
            } finally {
                isLoadingMore = false
                if (isActive) publish()
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun fetchFirstPage() {
        val page = marketRepository.getListings(
            search = search,
            hideSold = hideSold,
            filter = filter,
            sort = sort,
            cursor = null
        )
        listings = page.listings
        cursor = page.nextCursor
        hasMore = page.nextCursor != null
        isLoadingMore = false
        publish()
    }

    private fun publish() {
        // Expired and blocked items leave the list here; the database keeps them.
        val visible = listings.filter {
            !it.isExpired() && it.sellerId !in blockedUids
        }

        _uiState.value = UiState.Success(
            MarketContent(
                listings = visible,
                search = search,
                hideSold = hideSold,
                filter = filter,
                sort = sort,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore
            )
        )
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}

@Composable
fun MarketScreen(
    onOpenListing: (String) -> Unit,
    onCreateListing: () -> Unit,
    onOpenMyListings: () -> Unit,
    onOpenWishlist: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MarketViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var hasLoadedOnce by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        if (hasLoadedOnce) viewModel.refresh() else hasLoadedOnce = true
        onPauseOrDispose { }
    }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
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
            ScreenHeader(
                title = "Market",
                actions = {
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More Market options"
                            )
                        }

                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(text = "My listings") },
                                onClick = {
                                    menuOpen = false
                                    onOpenMyListings()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Wishlist") },
                                onClick = {
                                    menuOpen = false
                                    onOpenWishlist()
                                }
                            )
                        }
                    }
                }
            )

            if (isRefreshing) androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            AnimatedUiState(state, modifier = Modifier.weight(1f)) { animatedState ->
                when (val marketState = animatedState) {
                    UiState.Loading -> LoadingView(
                        modifier = Modifier.fillMaxSize(),
                        message = "Loading listings..."
                    )

                    is UiState.Error -> ErrorView(
                        modifier = Modifier.fillMaxSize(),
                        message = marketState.message,
                        onRetry = viewModel::load
                    )

                    UiState.Empty -> EmptyView(
                        modifier = Modifier.fillMaxSize(),
                        message = "Nothing is listed yet."
                    )

                    is UiState.Success -> MarketBody(
                        content = marketState.data,
                        onSearchChange = viewModel::onSearchChange,
                        onClearSearch = viewModel::clearSearch,
                        onToggleSold = viewModel::setHideSold,
                        onSelectCategory = viewModel::setCategory,
                        onSelectFilter = viewModel::setFilter,
                        onSelectSort = viewModel::setSort,
                        onLoadMore = viewModel::loadMore,
                        onOpenListing = onOpenListing,
                        onCreateListing = onCreateListing,
                        modifier = Modifier.fillMaxSize()
                    )
                }

            }
        }
    }
}

@Composable
private fun MarketBody(
    content: MarketContent,
    onSearchChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onToggleSold: (Boolean) -> Unit,
    onSelectCategory: (ListingCategory?) -> Unit,
    onSelectFilter: (ListingFilter?) -> Unit,
    onSelectSort: (ListingSort) -> Unit,
    onLoadMore: () -> Unit,
    onOpenListing: (String) -> Unit,
    onCreateListing: () -> Unit,
    modifier: Modifier = Modifier
) {
    val category = (content.filter as? ListingFilter.Category)?.value
    val dealType = (content.filter as? ListingFilter.DealTypeFilter)?.value
    val condition = (content.filter as? ListingFilter.ConditionFilter)?.value

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = content.search,
            onValueChange = onSearchChange,
            label = { Text(text = "Search by title") },
            singleLine = true,
            trailingIcon = {
                if (content.isSearching) {
                    IconButton(onClick = onClearSearch) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search"
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        if (content.isSearching) {
            Text(
                text = "Showing title matches, newest first.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = category == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text(text = "All") }
                )
                ListingCategory.entries.forEach { entry ->
                    FilterChip(
                        selected = category == entry,
                        onClick = {
                            onSelectCategory(if (category == entry) null else entry)
                        },
                        label = { Text(text = entry.label) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MenuChip(
                    label = dealType?.label ?: "Deal type",
                    selected = dealType != null,
                    options = DealType.entries.map { value ->
                        value.label to {
                            onSelectFilter(ListingFilter.DealTypeFilter(value))
                        }
                    },
                    onClear = { onSelectFilter(null) }
                )

                MenuChip(
                    label = condition?.label ?: "Condition",
                    selected = condition != null,
                    options = ListingCondition.entries.map { value ->
                        value.label to {
                            onSelectFilter(ListingFilter.ConditionFilter(value))
                        }
                    },
                    onClear = { onSelectFilter(null) }
                )

                FilterChip(
                    selected = content.sort == ListingSort.New,
                    onClick = { onSelectSort(ListingSort.New) },
                    label = { Text(text = "New") }
                )
                FilterChip(
                    selected = content.sort == ListingSort.PriceLow,
                    onClick = { onSelectSort(ListingSort.PriceLow) },
                    label = { Text(text = "Price low to high") }
                )
                FilterChip(
                    selected = !content.hideSold,
                    onClick = { onToggleSold(content.hideSold) },
                    label = { Text(text = "Show sold") }
                )
            }
        }

        Button(
            onClick = onCreateListing,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(text = "Sell something")
        }

        if (content.listings.isEmpty()) {
            EmptyView(
                modifier = Modifier.weight(1f),
                message = if (content.isSearching) {
                    "No listings match that title."
                } else {
                    "Nothing is listed yet. Be the first to sell something."
                }
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(content.listings, key = { it.id }) { listing ->
                ListingCard(listing = listing, onClick = { onOpenListing(listing.id) })
            }

            if (content.hasMore && !content.isSearching) {
                item(key = "load-more") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (content.isLoadingMore) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            OutlinedButton(onClick = onLoadMore) {
                                Text(text = "Load more")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Free", "Exchange", or the price with thousands separators. */
fun listingPriceLabel(listing: Listing): String = when (listing.dealType) {
    DealType.Free -> "Free"
    DealType.Exchange -> "Exchange"
    DealType.Sell -> String.format(Locale.US, "%,d", listing.price)
}

@Composable
fun ListingCard(
    listing: Listing,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val firstImage = listing.imageUrls.firstOrNull()
            if (firstImage != null) {
                RemoteImage(
                    url = firstImage,
                    contentDescription = listing.title,
                    maxDimension = 480,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(MaterialTheme.shapes.medium)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Storefront,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = listing.title.ifBlank { "Listing" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = listingPriceLabel(listing),
                    style = MaterialTheme.typography.titleSmall
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TagChip(text = listing.condition.label)
                    if (listing.status != ListingStatus.Available) {
                        TagChip(text = listing.status.label)
                    }
                }

                if (listing.pickupLocation.isNotBlank()) {
                    Text(
                        text = listing.pickupLocation,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
