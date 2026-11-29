package com.campussync.app.feature.market

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.Listing
import com.campussync.app.data.model.ListingStatus
import com.campussync.app.domain.repository.MarketRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class MyListingsViewModel @Inject constructor(
    private val marketRepository: MarketRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<List<Listing>>>(UiState.Loading)
    val uiState: StateFlow<UiState<List<Listing>>> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                _uiState.value = UiState.Success(marketRepository.getMyListings())
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your listings."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                _uiState.value = UiState.Success(marketRepository.getMyListings())
            } catch (error: Exception) {
                if (error is CancellationException) throw error
            }
        }
    }
}

@Composable
fun MyListingsScreen(
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyListingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        ScreenHeader(title = "My listings", onBack = onBack)

        when (val listingsState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Loading your listings..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = listingsState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "You haven't listed anything yet."
            )

            is UiState.Success -> {
                if (listingsState.data.isEmpty()) {
                    EmptyView(
                        modifier = Modifier.weight(1f),
                        message = "You haven't listed anything yet."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(listingsState.data, key = { it.id }) { listing ->
                            MyListingCard(
                                listing = listing,
                                onClick = { onOpenListing(listing.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MyListingCard(
    listing: Listing,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = listing.title.ifBlank { "Listing" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = listing.status.label)
                TagChip(text = listingPriceLabel(listing))
                if (listing.status == ListingStatus.Available && listing.isExpired()) {
                    TagChip(text = "Expired")
                }
            }

            Text(
                text = "${listing.wishlistCount} wishlisted · " +
                    "posted ${formatRelativeTime(listing.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
