package com.campussync.app.feature.knowledge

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
import androidx.compose.material3.Button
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
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.ExamType
import com.campussync.app.data.model.ResourceType
import com.campussync.app.data.model.StudyResource
import com.campussync.app.domain.repository.ResourceCursor
import com.campussync.app.domain.repository.ResourceFilter
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.ResourceSort
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class KnowledgeContent(
    val type: ResourceType,
    val resources: List<StudyResource>,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val sort: ResourceSort,
    val filter: ResourceFilter?,
    val search: String,
    val subjects: List<String>,
    val examYears: List<Int>
) {
    val isSearching: Boolean get() = search.isNotBlank()
}

/** The five Learn sections. The first three share the resource lists. */
enum class LearnSection(val label: String, val type: ResourceType?) {
    Notes("Notes", ResourceType.Note),
    Pyqs("PYQs", ResourceType.Pyq),
    Resources("Resources", ResourceType.Resource),
    Doubts("Doubts", null),
    Tutors("Tutors", null)
}

@HiltViewModel
class KnowledgeViewModel @Inject constructor(
    private val resourceRepository: ResourceRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<KnowledgeContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<KnowledgeContent>> = _uiState.asStateFlow()

    private val _searchText = MutableStateFlow("")
    val searchText: StateFlow<String> = _searchText.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var type = ResourceType.Note
    private var sort = ResourceSort.New
    private var filter: ResourceFilter? = null
    private var resources = emptyList<StudyResource>()
    private var blockedUids: Set<String> = emptySet()
    private var cursor: ResourceCursor? = null
    private var hasMore = false
    private var isLoadingMore = false
    private var loadJob: Job? = null
    private var searchJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        _uiState.value = UiState.Loading

        loadJob = viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                val page = resourceRepository.getResources(
                    type = type,
                    filter = filter,
                    sort = sort,
                    search = _searchText.value,
                    cursor = null
                )
                resources = page.resources
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                isLoadingMore = false
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load these resources."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                val page = resourceRepository.getResources(
                    type = type,
                    filter = filter,
                    sort = sort,
                    search = _searchText.value,
                    cursor = null
                )
                resources = page.resources
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh these resources."
            }
        }
    }

    fun selectType(next: ResourceType) {
        if (next == type) return
        type = next
        // Year and exam type only exist on PYQs, so filters do not carry over.
        filter = null
        load()
    }

    fun setSort(next: ResourceSort) {
        if (next == sort) return
        sort = next
        load()
    }

    fun setFilter(next: ResourceFilter?) {
        if (next == filter) return
        filter = next
        load()
    }

    fun onSearchChange(value: String) {
        _searchText.value = value.take(MAX_SEARCH)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            // One query after the typing pauses, not one per keystroke.
            delay(SEARCH_DEBOUNCE_MS)
            load()
        }
    }

    fun clearSearch() {
        if (_searchText.value.isEmpty()) return
        _searchText.value = ""
        searchJob?.cancel()
        load()
    }

    fun loadMore() {
        val currentCursor = cursor ?: return
        if (isLoadingMore) return

        isLoadingMore = true
        publish()

        viewModelScope.launch {
            try {
                val page = resourceRepository.getResources(
                    type = type,
                    filter = filter,
                    sort = sort,
                    search = _searchText.value,
                    cursor = currentCursor
                )
                resources = resources + page.resources
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more resources."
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
            KnowledgeContent(
                type = type,
                resources = resources.filter { it.authorId !in blockedUids },
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                sort = sort,
                filter = filter,
                search = _searchText.value,
                subjects = resources
                    .map { it.subject }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(MAX_SUBJECT_CHIPS),
                examYears = resources
                    .mapNotNull { it.examYear }
                    .distinct()
                    .sortedDescending()
                    .take(MAX_SUBJECT_CHIPS)
            )
        )
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 400L
        const val MAX_SEARCH = 100
        const val MAX_SUBJECT_CHIPS = 8
    }
}

@Composable
fun KnowledgeScreen(
    onOpenResource: (String) -> Unit,
    onUpload: () -> Unit,
    onOpenMine: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDoubt: (String) -> Unit,
    onAskDoubt: () -> Unit,
    onOpenMyDoubts: () -> Unit,
    onOpenMyAnswers: () -> Unit,
    onOpenTutor: (String) -> Unit,
    onEditTutorProfile: () -> Unit,
    onOpenTutoring: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: KnowledgeViewModel = hiltViewModel()
) {
    var section by rememberSaveable { mutableStateOf(LearnSection.Notes) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val searchText by viewModel.searchText.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var hasLoadedOnce by remember { mutableStateOf(false) }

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

    LaunchedEffect(section) {
        section.type?.let(viewModel::selectType)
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
                title = "Learn",
                actions = {
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More Learn options"
                            )
                        }

                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(text = "My uploads") },
                                onClick = {
                                    menuOpen = false
                                    onOpenMine()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Bookmarks") },
                                onClick = {
                                    menuOpen = false
                                    onOpenBookmarks()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "My doubts") },
                                onClick = {
                                    menuOpen = false
                                    onOpenMyDoubts()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "My answers") },
                                onClick = {
                                    menuOpen = false
                                    onOpenMyAnswers()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "My tutoring") },
                                onClick = {
                                    menuOpen = false
                                    onOpenTutoring()
                                }
                            )
                        }
                    }
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LearnSection.entries.forEach { entry ->
                    FilterChip(
                        selected = section == entry,
                        onClick = { section = entry },
                        label = { Text(text = entry.label) }
                    )
                }
            }

            if (section == LearnSection.Doubts) {
                DoubtsSection(
                    onOpenDoubt = onOpenDoubt,
                    onAskDoubt = onAskDoubt,
                    modifier = Modifier.weight(1f)
                )
            } else if (section == LearnSection.Tutors) {
                TutorsSection(
                    onOpenTutor = onOpenTutor,
                    onEditProfile = onEditTutorProfile,
                    onOpenTutoring = onOpenTutoring,
                    modifier = Modifier.weight(1f)
                )
            } else {
                when (val learnState = state) {
                    UiState.Loading -> LoadingView(
                        modifier = Modifier.weight(1f),
                        message = "Loading notes and papers..."
                    )

                    is UiState.Error -> ErrorView(
                        modifier = Modifier.weight(1f),
                        message = learnState.message,
                        onRetry = viewModel::load
                    )

                    UiState.Empty -> EmptyView(
                        modifier = Modifier.weight(1f),
                        message = "Nothing has been shared yet."
                    )

                    is UiState.Success -> KnowledgeBody(
                        content = learnState.data,
                        searchText = searchText,
                        onSearchChange = viewModel::onSearchChange,
                        onClearSearch = viewModel::clearSearch,
                        onSelectSort = viewModel::setSort,
                        onSelectFilter = viewModel::setFilter,
                        onLoadMore = viewModel::loadMore,
                        onOpenResource = onOpenResource,
                        onUpload = onUpload,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun KnowledgeBody(
    content: KnowledgeContent,
    searchText: String,
    onSearchChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectSort: (ResourceSort) -> Unit,
    onSelectFilter: (ResourceFilter?) -> Unit,
    onLoadMore: () -> Unit,
    onOpenResource: (String) -> Unit,
    onUpload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchText,
            onValueChange = onSearchChange,
            label = { Text(text = "Search by title") },
            singleLine = true,
            trailingIcon = {
                if (searchText.isNotEmpty()) {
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
                .padding(horizontal = 16.dp)
        )

        if (content.isSearching) {
            Text(
                text = "Showing title matches, newest first.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        } else {
            FilterRow(content = content, onSelectFilter = onSelectFilter)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = content.sort == ResourceSort.New,
                    onClick = { onSelectSort(ResourceSort.New) },
                    label = { Text(text = "New") }
                )
                FilterChip(
                    selected = content.sort == ResourceSort.Top,
                    onClick = { onSelectSort(ResourceSort.Top) },
                    label = { Text(text = "Top") }
                )
            }
        }

        Button(
            onClick = onUpload,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(text = "Upload")
        }

        if (content.resources.isEmpty()) {
            EmptyView(
                modifier = Modifier.weight(1f),
                message = if (content.isSearching) {
                    "No titles start with that search."
                } else {
                    "Nothing here yet. Upload the first one."
                }
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(content.resources, key = { it.id }) { resource ->
                ResourceCard(
                    resource = resource,
                    onClick = { onOpenResource(resource.id) }
                )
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
private fun FilterRow(
    content: KnowledgeContent,
    onSelectFilter: (ResourceFilter?) -> Unit
) {
    val semester = content.filter as? ResourceFilter.Semester
    val subject = content.filter as? ResourceFilter.Subject
    val examYear = content.filter as? ResourceFilter.ExamYear
    val examType = content.filter as? ResourceFilter.ExamTypeFilter

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = content.filter == null,
            onClick = { onSelectFilter(null) },
            label = { Text(text = "All") }
        )

        MenuChip(
            label = semester?.let { "Sem ${it.value}" } ?: "Semester",
            selected = semester != null,
            options = (1..8).map { value -> "$value" to { onSelectFilter(ResourceFilter.Semester(value)) } },
            onClear = { onSelectFilter(null) }
        )

        if (content.subjects.isNotEmpty()) {
            MenuChip(
                label = subject?.value ?: "Subject",
                selected = subject != null,
                options = content.subjects.map { value ->
                    value to { onSelectFilter(ResourceFilter.Subject(value)) }
                },
                onClear = { onSelectFilter(null) }
            )
        }

        if (content.type == ResourceType.Pyq) {
            if (content.examYears.isNotEmpty()) {
                MenuChip(
                    label = examYear?.let { "${it.value}" } ?: "Year",
                    selected = examYear != null,
                    options = content.examYears.map { value ->
                        "$value" to { onSelectFilter(ResourceFilter.ExamYear(value)) }
                    },
                    onClear = { onSelectFilter(null) }
                )
            }

            MenuChip(
                label = examType?.let { it.value.label } ?: "Exam type",
                selected = examType != null,
                options = ExamType.entries.map { value ->
                    value.label to { onSelectFilter(ResourceFilter.ExamTypeFilter(value)) }
                },
                onClear = { onSelectFilter(null) }
            )
        }
    }
}
