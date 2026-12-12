package com.campussync.app.feature.collab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.MyPartnerRequest
import com.campussync.app.data.model.PartnerPost
import com.campussync.app.domain.repository.PartnerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class MyPartnerPostsViewModel @Inject constructor(
    private val partnerRepository: PartnerRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<List<PartnerPost>>>(UiState.Loading)
    val uiState: StateFlow<UiState<List<PartnerPost>>> = _uiState.asStateFlow()

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val posts = partnerRepository.getMyPosts()
                _uiState.value = if (posts.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(posts)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your posts."
                )
            }
        }
    }
}

/**
 * The screen is resumed when the app returns, and a post may have changed while
 * the user was away, so it reloads then.
 */
@Composable
fun MyPartnerPostsScreen(
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyPartnerPostsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "My posts", onBack = onBack)

            when (val postsState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your posts..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = postsState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "You haven't posted a partner request yet."
                )

                is UiState.Success -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(postsState.data, key = { it.id }) { post ->
                        PartnerPostCard(post = post, onClick = { onOpenPost(post.id) })
                    }
                }
            }
        }
    }
}

@HiltViewModel
class MyPartnerRequestsViewModel @Inject constructor(
    private val partnerRepository: PartnerRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow<UiState<List<MyPartnerRequest>>>(UiState.Loading)
    val uiState: StateFlow<UiState<List<MyPartnerRequest>>> = _uiState.asStateFlow()

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val requests = partnerRepository.getMyRequests()
                _uiState.value = if (requests.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(requests)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your requests."
                )
            }
        }
    }
}

@Composable
fun MyPartnerRequestsScreen(
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyPartnerRequestsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "My requests", onBack = onBack)

            when (val requestsState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your requests..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = requestsState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "You haven't asked to join a partner post yet."
                )

                is UiState.Success -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(requestsState.data, key = { it.request.uid + it.post?.id }) {
                        request ->
                        MyRequestCard(
                            item = request,
                            onClick = {
                                request.post?.let { onOpenPost(it.id) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MyRequestCard(
    item: MyPartnerRequest,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = item.post?.title ?: "Post removed",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "@${item.post?.authorUsername.orEmpty().ifBlank { "student" }} · " +
                    (item.post?.subject ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.request.message.isNotBlank()) {
                Text(
                    text = item.request.message,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            TagChip(text = item.request.status.label)
        }
    }
}
