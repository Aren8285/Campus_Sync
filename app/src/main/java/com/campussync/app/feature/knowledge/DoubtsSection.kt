package com.campussync.app.feature.knowledge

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
import com.campussync.app.core.ui.components.MenuChip
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.Doubt
import com.campussync.app.data.model.DoubtStatus
import com.campussync.app.domain.repository.DoubtCursor
import com.campussync.app.domain.repository.DoubtFilter
import com.campussync.app.domain.repository.DoubtRepository
import com.campussync.app.domain.repository.DoubtSort
import com.campussync.app.domain.repository.DoubtStatusFilter
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DoubtsContent(
    val doubts: List<Doubt>,
    val status: DoubtStatusFilter,
    val filter: DoubtFilter?,
    val sort: DoubtSort,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val subjects: List<String>
)

@HiltViewModel
class DoubtsViewModel @Inject constructor(
    private val doubtRepository: DoubtRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<DoubtsContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<DoubtsContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var status = DoubtStatusFilter.Open
    private var filter: DoubtFilter? = null
    private var sort = DoubtSort.New
    private var doubts = emptyList<Doubt>()
    private var blockedUids: Set<String> = emptySet()
    private var cursor: DoubtCursor? = null
    private var hasMore = false
    private var isLoadingMore = false

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                val page = doubtRepository.getDoubts(
                    status = status,
                    filter = filter,
                    sort = sort,
                    cursor = null
                )
                doubts = page.doubts
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                isLoadingMore = false
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the doubts."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                val page = doubtRepository.getDoubts(
                    status = status,
                    filter = filter,
                    sort = sort,
                    cursor = null
                )
                doubts = page.doubts
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh the doubts."
            }
        }
    }

    fun setStatus(next: DoubtStatusFilter) {
        if (next == status) return
        status = next
        load()
    }

    fun setFilter(next: DoubtFilter?) {
        if (next == filter) return
        filter = next
        load()
    }

    fun setSort(next: DoubtSort) {
        if (next == sort) return
        sort = next
        load()
    }

    fun loadMore() {
        val currentCursor = cursor ?: return
        if (isLoadingMore) return

        isLoadingMore = true
        publish()

        viewModelScope.launch {
            try {
                val page = doubtRepository.getDoubts(
                    status = status,
                    filter = filter,
                    sort = sort,
                    cursor = currentCursor
                )
                doubts = doubts + page.doubts
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more doubts."
            } finally {
                isLoadingMore = false
                publish()
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun publish() {
        _uiState.value = UiState.Success(
            DoubtsContent(
                doubts = doubts.filter { it.authorId !in blockedUids },
                status = status,
                filter = filter,
                sort = sort,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                subjects = doubts
                    .map { it.subject }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(8)
            )
        )
    }
}

@Composable
fun DoubtsSection(
    onOpenDoubt: (String) -> Unit,
    onAskDoubt: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DoubtsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (val doubtsState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.fillMaxSize(),
                message = "Loading doubts..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.fillMaxSize(),
                message = doubtsState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.fillMaxSize(),
                message = "No doubts have been asked yet."
            )

            is UiState.Success -> DoubtsBody(
                content = doubtsState.data,
                onSelectStatus = viewModel::setStatus,
                onSelectFilter = viewModel::setFilter,
                onSelectSort = viewModel::setSort,
                onLoadMore = viewModel::loadMore,
                onOpenDoubt = onOpenDoubt,
                onAskDoubt = onAskDoubt
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun DoubtsBody(
    content: DoubtsContent,
    onSelectStatus: (DoubtStatusFilter) -> Unit,
    onSelectFilter: (DoubtFilter?) -> Unit,
    onSelectSort: (DoubtSort) -> Unit,
    onLoadMore: () -> Unit,
    onOpenDoubt: (String) -> Unit,
    onAskDoubt: () -> Unit
) {
    val semester = content.filter as? DoubtFilter.Semester
    val subject = content.filter as? DoubtFilter.Subject

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DoubtStatusFilter.entries.forEach { entry ->
                FilterChip(
                    selected = content.status == entry,
                    onClick = { onSelectStatus(entry) },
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
            FilterChip(
                selected = content.filter == null,
                onClick = { onSelectFilter(null) },
                label = { Text(text = "Any") }
            )

            MenuChip(
                label = semester?.let { "Sem ${it.value}" } ?: "Semester",
                selected = semester != null,
                options = (1..8).map { value ->
                    "$value" to { onSelectFilter(DoubtFilter.Semester(value)) }
                },
                onClear = { onSelectFilter(null) }
            )

            if (content.subjects.isNotEmpty()) {
                MenuChip(
                    label = subject?.value ?: "Subject",
                    selected = subject != null,
                    options = content.subjects.map { value ->
                        value to { onSelectFilter(DoubtFilter.Subject(value)) }
                    },
                    onClear = { onSelectFilter(null) }
                )
            }

            FilterChip(
                selected = content.sort == DoubtSort.New,
                onClick = { onSelectSort(DoubtSort.New) },
                label = { Text(text = "New") }
            )
            FilterChip(
                selected = content.sort == DoubtSort.Top,
                onClick = { onSelectSort(DoubtSort.Top) },
                label = { Text(text = "Top") }
            )
        }

        Button(
            onClick = onAskDoubt,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(text = "Ask a doubt")
        }

        if (content.doubts.isEmpty()) {
            EmptyView(
                modifier = Modifier.weight(1f),
                message = "No doubts match these filters."
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(content.doubts, key = { it.id }) { doubt ->
                DoubtCard(doubt = doubt, onClick = { onOpenDoubt(doubt.id) })
            }

            if (content.hasMore) {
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

@Composable
fun DoubtCard(
    doubt: Doubt,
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
                text = doubt.title.ifBlank { "Untitled doubt" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = doubt.subject.ifBlank { "General" })
                TagChip(text = "Sem ${doubt.semester}")
                if (doubt.status == DoubtStatus.Solved) {
                    TagChip(text = "Solved")
                }
            }

            Text(
                text = "${doubt.answerCount} answers · ${doubt.score} upvotes",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "${doubt.authorName.ifBlank { "Student" }} · " +
                    formatRelativeTime(doubt.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
