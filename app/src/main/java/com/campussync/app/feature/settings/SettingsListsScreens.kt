package com.campussync.app.feature.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.R
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.StudyResource
import com.campussync.app.data.model.WishlistItem
import com.campussync.app.domain.repository.MarketRepository
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ------------------------------------------------------------- blocked users

data class BlockedUiState(
    val content: UiState<List<com.campussync.app.data.model.UserProfile>> = UiState.Loading,
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class BlockedUsersViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BlockedUiState())
    val uiState: StateFlow<BlockedUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.update { it.copy(content = UiState.Loading) }

        viewModelScope.launch {
            try {
                val users = settingsRepository.getBlockedUsers()
                _uiState.update {
                    it.copy(
                        content = if (users.isEmpty()) UiState.Empty else UiState.Success(users)
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        content = UiState.Error(
                            error.message ?: "We couldn't load your blocked students."
                        )
                    )
                }
            }
        }
    }

    fun unblock(uid: String) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }

        viewModelScope.launch {
            try {
                safetyRepository.setBlocked(uid, false)
                _uiState.update { it.copy(isBusy = false, message = "Student unblocked.") }
                load()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        message = error.message ?: "We couldn't unblock this student."
                    )
                }
            }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}

@Composable
fun BlockedUsersScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BlockedUsersViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    androidx.compose.material3.Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            androidx.compose.material3.SnackbarHost(hostState = snackbarHostState)
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = stringResource(R.string.settings_blocked), onBack = onBack)

            when (val contentState = state.content) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = stringResource(R.string.settings_blocked_loading)
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = contentState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = stringResource(R.string.settings_blocked_empty)
                )

                is UiState.Success -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(contentState.data, key = { it.uid }) { user ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = user.name.ifBlank { "Student" },
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (user.username.isBlank()) {
                                            ""
                                        } else {
                                            "@${user.username}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { viewModel.unblock(user.uid) },
                                    enabled = !state.isBusy
                                ) {
                                    Text(text = stringResource(R.string.settings_blocked_unblock))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- saved items

enum class SavedSection(val labelRes: Int) {
    Resources(R.string.settings_saved_bookmarks),
    Wishlist(R.string.settings_saved_wishlist)
}

data class SavedContent(
    val section: SavedSection,
    val resources: List<StudyResource>,
    val wishlist: List<WishlistItem>
)

@HiltViewModel
class SavedItemsViewModel @Inject constructor(
    private val resourceRepository: ResourceRepository,
    private val marketRepository: MarketRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<SavedContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<SavedContent>> = _uiState.asStateFlow()

    private var section = SavedSection.Resources
    private var resources = emptyList<StudyResource>()
    private var wishlist = emptyList<WishlistItem>()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val blocked = runCatching { safetyRepository.getBlockedUids() }
                    .getOrDefault(emptyList())
                    .toSet()
                resources = resourceRepository.getBookmarkedResources()
                    .filter { it.authorId !in blocked }
                wishlist = marketRepository.getWishlist()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your saved items."
                )
            }
        }
    }

    fun select(next: SavedSection) {
        if (next == section) return
        section = next
        if (_uiState.value is UiState.Success) publish()
    }

    private fun publish() {
        _uiState.value = UiState.Success(
            SavedContent(section = section, resources = resources, wishlist = wishlist)
        )
    }
}

@Composable
fun SavedItemsScreen(
    onBack: () -> Unit,
    onOpenResource: (String) -> Unit,
    onOpenListing: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SavedItemsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var hasLoadedOnce by remember { mutableStateOf(false) }

    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (hasLoadedOnce) viewModel.load() else hasLoadedOnce = true
        onPauseOrDispose { }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_saved), onBack = onBack)

        when (val contentState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = stringResource(R.string.settings_saved_loading)
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = contentState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = stringResource(R.string.settings_saved_empty)
            )

            is UiState.Success -> {
                val content = contentState.data

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SavedSection.entries.forEach { entry ->
                        FilterChip(
                            selected = content.section == entry,
                            onClick = { viewModel.select(entry) },
                            label = { Text(text = stringResource(entry.labelRes)) }
                        )
                    }
                }

                val empty = when (content.section) {
                    SavedSection.Resources -> content.resources.isEmpty()
                    SavedSection.Wishlist -> content.wishlist.isEmpty()
                }

                if (empty) {
                    EmptyView(
                        modifier = Modifier.weight(1f),
                        message = stringResource(R.string.settings_saved_empty)
                    )
                } else if (content.section == SavedSection.Resources) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(content.resources, key = { it.id }) { resource ->
                            SavedCard(
                                title = resource.title,
                                subtitle = resource.subject,
                                onClick = { onOpenResource(resource.id) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(content.wishlist, key = { it.listingId }) { item ->
                            SavedCard(
                                title = item.title.ifBlank { "Listing" },
                                subtitle = formatRelativeTime(item.createdAt),
                                onClick = { onOpenListing(item.listingId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ------------------------------------------------------------------- language

@Composable
fun LanguageScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_language), onBack = onBack)

        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = stringResource(R.string.settings_language_english), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.settings_language_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------------------------------------------------------------------- about

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val packageInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = packageInfo?.versionName ?: "1.0"
    val versionCode = packageInfo?.let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            it.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            it.versionCode.toLong()
        }
    } ?: 1L

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_about), onBack = onBack)

        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.settings_about_version, versionName, versionCode),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.settings_about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
