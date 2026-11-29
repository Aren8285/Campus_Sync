package com.campussync.app.feature.collab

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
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
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.PartnerKind
import com.campussync.app.data.model.PartnerPost
import com.campussync.app.data.model.PartnerPostStatus
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.PartnerCursor
import com.campussync.app.domain.repository.PartnerRepository
import com.campussync.app.domain.repository.StudentCursor
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class CollabSection(val label: String) {
    Study("Study partners"),
    Project("Project partners"),
    Discover("Discover students")
}

data class PartnerListContent(
    val kind: PartnerKind,
    val posts: List<PartnerPost>,
    val suggestions: List<PartnerPost>,
    val subject: String?,
    val subjects: List<String>,
    val hasMore: Boolean,
    val isLoadingMore: Boolean
)

data class DiscoverContent(
    val skill: String,
    val students: List<UserProfile>,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val searched: Boolean
)

@HiltViewModel
class CollabViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val partnerRepository: PartnerRepository
) : ViewModel() {

    private val _section = MutableStateFlow(CollabSection.Study)
    val section: StateFlow<CollabSection> = _section.asStateFlow()

    private val _listState = MutableStateFlow<UiState<PartnerListContent>>(UiState.Loading)
    val listState: StateFlow<UiState<PartnerListContent>> = _listState.asStateFlow()

    private val _skill = MutableStateFlow("")
    val skill: StateFlow<String> = _skill.asStateFlow()

    private val _discoverState = MutableStateFlow<UiState<DiscoverContent>>(
        UiState.Success(
            DiscoverContent(
                skill = "",
                students = emptyList(),
                hasMore = false,
                isLoadingMore = false,
                searched = false
            )
        )
    )
    val discoverState: StateFlow<UiState<DiscoverContent>> = _discoverState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var profile: UserProfile? = null
    private var subject: String? = null
    private var posts = emptyList<PartnerPost>()
    private var cursor: PartnerCursor? = null
    private var hasMore = false
    private var isLoadingMore = false

    private var students = emptyList<UserProfile>()
    private var studentCursor: StudentCursor? = null
    private var hasMoreStudents = false
    private var isLoadingMoreStudents = false
    private var searched = false
    private var searchJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                profile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening Collab.")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _listState.value = UiState.Error(
                    error.message ?: "We couldn't load Collab."
                )
                return@launch
            }
            loadPosts()
        }
    }

    fun refresh() {
        if (_section.value == CollabSection.Discover) {
            if (searched) viewModelScope.launch { findStudents(_skill.value.trim()) }
            return
        }
        if (_listState.value is UiState.Success) loadPosts()
    }

    fun show(next: CollabSection) {
        if (next == _section.value) return
        _section.value = next
        if (next != CollabSection.Discover) {
            // A subject filter belongs to one kind of post.
            subject = null
            loadPosts()
        }
    }

    fun setSubject(next: String?) {
        if (next == subject) return
        subject = next
        loadPosts()
    }

    fun loadMore() {
        val currentCursor = cursor ?: return
        if (isLoadingMore) return

        isLoadingMore = true
        publish()

        viewModelScope.launch {
            try {
                val page = partnerRepository.getPosts(
                    kind = currentKind(),
                    subject = subject,
                    cursor = currentCursor
                )
                posts = posts + page.posts
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more posts."
            } finally {
                isLoadingMore = false
                publish()
            }
        }
    }

    fun onSkillChange(value: String) {
        if (value.length > 60 || value == _skill.value) return
        _skill.value = value
        searchJob?.cancel()

        if (value.trim().length < 2) {
            students = emptyList()
            studentCursor = null
            hasMoreStudents = false
            searched = false
            publishDiscover()
            return
        }

        // One search per pause, not one per keystroke.
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            findStudents(value.trim())
        }
    }

    fun searchNow() {
        val term = _skill.value.trim()
        if (term.length < 2) return
        searchJob?.cancel()
        viewModelScope.launch { findStudents(term) }
    }

    fun loadMoreStudents() {
        val currentCursor = studentCursor ?: return
        if (isLoadingMoreStudents) return

        isLoadingMoreStudents = true
        publishDiscover()

        viewModelScope.launch {
            try {
                val page = partnerRepository.discoverStudents(_skill.value, currentCursor)
                students = students + page.students
                studentCursor = page.nextCursor
                hasMoreStudents = page.nextCursor != null
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more students."
            } finally {
                isLoadingMoreStudents = false
                publishDiscover()
            }
        }
    }

    private suspend fun findStudents(term: String) {
        _discoverState.value = UiState.Loading

        try {
            val page = partnerRepository.discoverStudents(term, cursor = null)
            students = page.students
            studentCursor = page.nextCursor
            hasMoreStudents = page.nextCursor != null
            isLoadingMoreStudents = false
            searched = true
            publishDiscover()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            _discoverState.value = UiState.Error(
                error.message ?: "We couldn't search students."
            )
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun currentKind(): PartnerKind =
        if (_section.value == CollabSection.Project) PartnerKind.Project else PartnerKind.Study

    private fun loadPosts() {
        _listState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val page = partnerRepository.getPosts(
                    kind = currentKind(),
                    subject = subject,
                    cursor = null
                )
                posts = page.posts
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                isLoadingMore = false
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _listState.value = UiState.Error(
                    error.message ?: "We couldn't load partner posts."
                )
            }
        }
    }

    private fun publish() {
        _listState.value = UiState.Success(
            PartnerListContent(
                kind = currentKind(),
                posts = posts,
                suggestions = suggest(posts),
                subject = subject,
                subjects = posts
                    .map { it.subject }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(8),
                hasMore = hasMore,
                isLoadingMore = isLoadingMore
            )
        )
    }

    private fun publishDiscover() {
        _discoverState.value = UiState.Success(
            DiscoverContent(
                skill = _skill.value,
                students = students,
                hasMore = hasMoreStudents,
                isLoadingMore = isLoadingMoreStudents,
                searched = searched
            )
        )
    }

    /**
     * Client-side relevance for the first page only: +2 for every skill or
     * interest found in the subject or needed skills, +1 when the department
     * matches. No extra queries.
     */
    private fun suggest(posts: List<PartnerPost>): List<PartnerPost> {
        val me = profile ?: return emptyList()
        val tags = (me.skills + me.interests)
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
        val department = me.department.trim().lowercase()

        if (tags.isEmpty() && department.isBlank()) return emptyList()

        return posts
            .filter { it.status == PartnerPostStatus.Open }
            .map { post ->
                val haystack = (post.subject + " " + post.skillsNeeded.joinToString(" "))
                    .lowercase()
                var score = 0
                tags.forEach { tag -> if (haystack.contains(tag)) score += 2 }
                if (department.isNotBlank() && haystack.contains(department)) score += 1
                post to score
            }
            .filter { (_, score) -> score > 0 }
            .sortedByDescending { (_, score) -> score }
            .take(4)
            .map { (post, _) -> post }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 400L
    }
}

@Composable
fun CollabScreen(
    onOpenPost: (String) -> Unit,
    onCreatePost: (PartnerKind) -> Unit,
    onOpenMyPosts: () -> Unit,
    onOpenMyRequests: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenStudent: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CollabViewModel = hiltViewModel()
) {
    val section by viewModel.section.collectAsStateWithLifecycle()
    val listState by viewModel.listState.collectAsStateWithLifecycle()
    val discoverState by viewModel.discoverState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.skill.collectAsStateWithLifecycle()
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
                title = "Collab",
                onBack = null,
                actions = {
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More Collab options"
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(text = "My posts") },
                                onClick = {
                                    menuOpen = false
                                    onOpenMyPosts()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "My requests") },
                                onClick = {
                                    menuOpen = false
                                    onOpenMyRequests()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Leaderboard") },
                                onClick = {
                                    menuOpen = false
                                    onOpenLeaderboard()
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
                CollabSection.entries.forEach { entry ->
                    FilterChip(
                        selected = section == entry,
                        onClick = { viewModel.show(entry) },
                        label = { Text(text = entry.label) }
                    )
                }
            }

            if (section == CollabSection.Discover) {
                DiscoverBody(
                    state = discoverState,
                    query = searchQuery,
                    onSkillChange = viewModel::onSkillChange,
                    onSearch = viewModel::searchNow,
                    onLoadMore = viewModel::loadMoreStudents,
                    onOpenStudent = onOpenStudent,
                    modifier = Modifier.weight(1f)
                )
            } else {
                when (val partnerState = listState) {
                    UiState.Loading -> LoadingView(
                        modifier = Modifier.weight(1f),
                        message = "Loading partner posts..."
                    )

                    is UiState.Error -> ErrorView(
                        modifier = Modifier.weight(1f),
                        message = partnerState.message,
                        onRetry = viewModel::load
                    )

                    UiState.Empty -> EmptyView(
                        modifier = Modifier.weight(1f),
                        message = "No partner posts yet."
                    )

                    is UiState.Success -> PartnerListBody(
                        content = partnerState.data,
                        onSelectSubject = viewModel::setSubject,
                        onLoadMore = viewModel::loadMore,
                        onOpenPost = onOpenPost,
                        onCreatePost = { onCreatePost(partnerState.data.kind) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PartnerListBody(
    content: PartnerListContent,
    onSelectSubject: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onOpenPost: (String) -> Unit,
    onCreatePost: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = content.subject == null,
                    onClick = { onSelectSubject(null) },
                    label = { Text(text = "All subjects") }
                )
                if (content.subjects.isNotEmpty()) {
                    MenuChip(
                        label = content.subject ?: "Subject",
                        selected = content.subject != null,
                        options = content.subjects.map { value ->
                            value to { onSelectSubject(value) }
                        },
                        onClear = { onSelectSubject(null) }
                    )
                }
                FilterChip(
                    selected = true,
                    onClick = { },
                    label = { Text(text = "Newest first") }
                )
            }
        }

        item(key = "create") {
            Button(
                onClick = onCreatePost,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Post a request")
            }
        }

        if (content.suggestions.isNotEmpty()) {
            item(key = "suggested-title") {
                Text(
                    text = "Suggested for you",
                    style = MaterialTheme.typography.titleSmall
                )
            }
            item(key = "suggested") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(content.suggestions, key = { "s-${it.id}" }) { post ->
                        SuggestedCard(post = post, onClick = { onOpenPost(post.id) })
                    }
                }
            }
        }

        if (content.posts.isEmpty()) {
            item(key = "empty") {
                EmptyView(
                    message = if (content.kind == PartnerKind.Study) {
                        "No study partner posts yet. Be the first."
                    } else {
                        "No project partner posts yet. Be the first."
                    }
                )
            }
        }

        items(content.posts, key = { it.id }) { post ->
            PartnerPostCard(post = post, onClick = { onOpenPost(post.id) })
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

@Composable
private fun SuggestedCard(
    post: PartnerPost,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .size(width = 200.dp, height = 96.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = post.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = post.subject,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PartnerPostCard(
    post: PartnerPost,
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
                text = post.title.ifBlank { "Partner request" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = post.subject.ifBlank { "General" })
                TagChip(text = post.status.label)
                post.teamSize?.let { TagChip(text = "Team of $it") }
            }

            if (post.skillsNeeded.isNotEmpty()) {
                Text(
                    text = "Needs: ${post.skillsNeeded.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = "${post.authorName.ifBlank { "Student" }} · " +
                    "${post.requestCount} requests",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiscoverBody(
    state: UiState<DiscoverContent>,
    query: String,
    onSkillChange: (String) -> Unit,
    onSearch: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenStudent: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onSkillChange,
            label = { Text(text = "Find students by skill") },
            placeholder = { Text(text = "kotlin, design, python") },
            singleLine = true,
            trailingIcon = {
                OutlinedButton(
                    onClick = onSearch,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text(text = "Find")
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )

        when (state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Searching students..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = state.message,
                onRetry = onSearch
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "No students list that skill."
            )

            is UiState.Success -> {
                val content = state.data
                if (!content.searched) {
                    EmptyView(
                        modifier = Modifier.weight(1f),
                        message = "Type a skill to find classmates who list it."
                    )
                } else if (content.students.isEmpty()) {
                    EmptyView(
                        modifier = Modifier.weight(1f),
                        message = "No students list \"${content.skill}\" yet."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(content.students, key = { it.uid }) { student ->
                            StudentCard(
                                student = student,
                                onClick = { onOpenStudent(student.uid) }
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
        }
    }
}

@Composable
private fun StudentCard(
    student: UserProfile,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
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
                text = student.name.ifBlank { "Student" },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "@${student.username.ifBlank { "student" }} · " +
                    listOf(student.department, student.year)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                student.skills.take(3).forEach { skill ->
                    TagChip(text = skill)
                }
            }
            Text(
                text = "${student.karma} karma",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
