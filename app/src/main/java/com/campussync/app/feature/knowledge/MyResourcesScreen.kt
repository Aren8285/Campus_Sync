package com.campussync.app.feature.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.StudyResource
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MySection(val label: String) {
    Uploads("My uploads"),
    Bookmarks("Bookmarks")
}

data class MyResourcesContent(
    val section: MySection,
    val uploads: List<StudyResource>,
    val bookmarks: List<StudyResource>
) {
    val items: List<StudyResource>
        get() = if (section == MySection.Uploads) uploads else bookmarks
}

@HiltViewModel
class MyResourcesViewModel @Inject constructor(
    private val resourceRepository: ResourceRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MyResourcesContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<MyResourcesContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var section = MySection.Uploads
    private var uploads = emptyList<StudyResource>()
    private var bookmarks = emptyList<StudyResource>()
    private var blockedUids: Set<String> = emptySet()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                uploads = resourceRepository.getMyResources()
                bookmarks = resourceRepository.getBookmarkedResources()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your Learn items."
                )
            }
        }
    }

    fun select(next: MySection) {
        if (next == section) return
        section = next
        // The first load publishes with whichever section is selected by then.
        if (_uiState.value is UiState.Success) publish()
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return
        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                uploads = resourceRepository.getMyResources()
                bookmarks = resourceRepository.getBookmarkedResources()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh your Learn items."
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun publish() {
        _uiState.value = UiState.Success(
            MyResourcesContent(
                section = section,
                uploads = uploads.filter { it.authorId !in blockedUids },
                bookmarks = bookmarks.filter { it.authorId !in blockedUids }
            )
        )
    }
}

@Composable
fun MyResourcesScreen(
    onBack: () -> Unit,
    onOpenResource: (String) -> Unit,
    startOnBookmarks: Boolean = false,
    modifier: Modifier = Modifier,
    viewModel: MyResourcesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var hasLoadedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(startOnBookmarks) {
        if (startOnBookmarks) viewModel.select(MySection.Bookmarks)
    }

    LifecycleResumeEffect(Unit) {
        if (hasLoadedOnce) {
            viewModel.refresh()
        } else {
            hasLoadedOnce = true
        }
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
            ScreenHeader(title = "My Learn", onBack = onBack)

            when (val mineState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your uploads..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = mineState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "Nothing saved yet."
                )

                is UiState.Success -> {
                    val content = mineState.data

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MySection.entries.forEach { entry ->
                            FilterChip(
                                selected = content.section == entry,
                                onClick = { viewModel.select(entry) },
                                label = { Text(text = entry.label) }
                            )
                        }
                    }

                    if (content.items.isEmpty()) {
                        EmptyView(
                            modifier = Modifier.weight(1f),
                            message = if (content.section == MySection.Uploads) {
                                "You haven't uploaded anything yet."
                            } else {
                                "Bookmark a resource to find it here."
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(content.items, key = { it.id }) { resource ->
                                ResourceCard(
                                    resource = resource,
                                    onClick = { onOpenResource(resource.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
