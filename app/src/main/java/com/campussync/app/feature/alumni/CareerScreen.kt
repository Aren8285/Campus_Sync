package com.campussync.app.feature.alumni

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ReportDialog
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.CareerComment
import com.campussync.app.data.model.CareerKind
import com.campussync.app.data.model.CareerPost
import com.campussync.app.data.model.ReportReason
import com.campussync.app.data.model.ReportTarget
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.CareerCursor
import com.campussync.app.domain.repository.CareerRepository
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ------------------------------------------------------------------- list

data class CareerContent(
    val posts: List<CareerPost>,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val myUid: String
)

@HiltViewModel
class CareerViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val careerRepository: CareerRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<CareerContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<CareerContent>> = _uiState.asStateFlow()

    private var cursor: CareerCursor? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val uid = authRepository.currentUser()?.uid.orEmpty()
                val page = careerRepository.getPosts(null)
                cursor = page.next
                _uiState.value = UiState.Success(
                    CareerContent(
                        posts = page.posts,
                        hasMore = page.next != null,
                        isLoadingMore = false,
                        myUid = uid
                    )
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load career posts."
                )
            }
        }
    }

    fun loadMore() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (content.isLoadingMore || !content.hasMore) return
        val next = cursor ?: return

        _uiState.value = UiState.Success(content.copy(isLoadingMore = true))

        viewModelScope.launch {
            try {
                val page = careerRepository.getPosts(next)
                cursor = page.next
                _uiState.value = UiState.Success(
                    content.copy(
                        posts = content.posts + page.posts,
                        hasMore = page.next != null,
                        isLoadingMore = false
                    )
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Success(content.copy(isLoadingMore = false))
            }
        }
    }

    fun toggleUpvote(post: CareerPost) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                careerRepository.toggleUpvote(post)
                val page = careerRepository.getPosts(null)
                cursor = page.next
                _uiState.value = UiState.Success(
                    content.copy(
                        posts = page.posts,
                        hasMore = page.next != null
                    )
                )
            } catch (_: Exception) {
                // The list simply keeps its previous vote state.
            }
        }
    }
}

@Composable
fun CareerSection(
    isAlumni: Boolean,
    onCreate: () -> Unit,
    onOpenPost: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CareerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        if (isAlumni) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "Write a career post")
                }
            }
        }

        when (val careerState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.weight(1f),
                message = "Loading career posts..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.weight(1f),
                message = careerState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.weight(1f),
                message = "No career posts yet."
            )

            is UiState.Success -> {
                if (careerState.data.posts.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No career posts yet.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Alumni can share advice, stories, or an ask-me-anything.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(careerState.data.posts, key = { it.id }) { post ->
                            CareerCard(
                                post = post,
                                upvoted = post.hasUpvoted(careerState.data.myUid),
                                onOpen = { onOpenPost(post.id) },
                                onUpvote = { viewModel.toggleUpvote(post) }
                            )
                        }

                        if (careerState.data.hasMore) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (careerState.data.isLoadingMore) {
                                        CircularProgressIndicator()
                                    } else {
                                        OutlinedButton(onClick = viewModel::loadMore) {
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
private fun CareerCard(
    post: CareerPost,
    upvoted: Boolean,
    onOpen: () -> Unit,
    onUpvote: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = post.kind.label)
                TagChip(text = "${post.commentCount} comments")
            }

            Text(text = post.title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = post.body,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3
            )
            Text(
                text = "${post.authorName.ifBlank { "Alumnus" }} • " +
                    formatRelativeTime(post.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            TextButton(onClick = onUpvote) {
                Text(text = if (upvoted) "Upvoted ${post.score}" else "Upvote ${post.score}")
            }
        }
    }
}

// ----------------------------------------------------------------- detail

data class CareerDetailContent(
    val post: CareerPost,
    val comments: List<CareerComment>,
    val myUid: String
)

data class CareerDetailUiState(
    val content: UiState<CareerDetailContent> = UiState.Loading,
    val draft: String = "",
    val isBusy: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

@HiltViewModel
class CareerDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val careerRepository: CareerRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val postId: String = savedStateHandle.get<String>("postId").orEmpty()

    private val _uiState = MutableStateFlow(CareerDetailUiState())
    val uiState: StateFlow<CareerDetailUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val uid = authRepository.currentUser()?.uid
        if (uid == null || postId.isBlank()) {
            _uiState.update {
                it.copy(content = UiState.Error("This post could not be found."))
            }
            return
        }

        _uiState.update { it.copy(content = UiState.Loading) }

        viewModelScope.launch {
            try {
                val post = careerRepository.getPost(postId)
                if (post == null) {
                    _uiState.update { it.copy(content = UiState.Error("This post is gone.")) }
                    return@launch
                }
                val comments = careerRepository.getComments(postId)
                _uiState.update {
                    it.copy(content = UiState.Success(CareerDetailContent(post, comments, uid)))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        content = UiState.Error(
                            error.message ?: "We couldn't load this post."
                        )
                    )
                }
            }
        }
    }

    fun onDraftChange(value: String) {
        if (value.length > CareerRepository.MAX_COMMENT) return
        _uiState.update { it.copy(draft = value) }
    }

    fun refreshPost() {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                val post = careerRepository.getPost(postId) ?: return@launch
                val comments = careerRepository.getComments(postId)
                _uiState.update {
                    it.copy(content = UiState.Success(content.copy(post = post, comments = comments)))
                }
            } catch (_: Exception) {
                // Keep the current copy.
            }
        }
    }

    fun addComment() {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return
        val body = _uiState.value.draft.trim()
        if (body.isEmpty() || _uiState.value.isBusy) return

        _uiState.update { it.copy(isBusy = true, error = null) }

        viewModelScope.launch {
            try {
                careerRepository.addComment(content.post, body)
                val post = careerRepository.getPost(postId) ?: content.post
                val comments = careerRepository.getComments(postId)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        draft = "",
                        content = UiState.Success(content.copy(post = post, comments = comments))
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        error = error.message ?: "We couldn't add your comment."
                    )
                }
            }
        }
    }

    fun toggleUpvote() {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                careerRepository.toggleUpvote(content.post)
                val post = careerRepository.getPost(postId) ?: return@launch
                _uiState.update {
                    it.copy(content = UiState.Success(content.copy(post = post)))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(error = error.message ?: "We couldn't save your upvote.")
                }
            }
        }
    }

    fun deleteComment(comment: CareerComment) {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                careerRepository.deleteComment(content.post, comment)
                val post = careerRepository.getPost(postId) ?: content.post
                val comments = careerRepository.getComments(postId)
                _uiState.update {
                    it.copy(content = UiState.Success(content.copy(post = post, comments = comments)))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(error = error.message ?: "We couldn't delete this comment.")
                }
            }
        }
    }

    fun report(reason: ReportReason, details: String) {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                safetyRepository.report(
                    target = ReportTarget.CareerPost,
                    targetId = content.post.id,
                    reportedUserId = content.post.authorId,
                    reason = reason,
                    details = details
                )
                _uiState.update { it.copy(message = "Report sent.") }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(error = error.message ?: "We couldn't send your report.")
                }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

@Composable
fun CareerPostDetailScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CareerDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var reportOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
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
            ScreenHeader(title = "Career post", onBack = onBack)

            when (val contentState = state.content) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading post..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = contentState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "This post is gone."
                )

                is UiState.Success -> {
                    val content = contentState.data
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TagChip(text = content.post.kind.label)
                                TagChip(text = formatRelativeTime(content.post.createdAt))
                            }
                        }
                        item {
                            Text(
                                text = content.post.title,
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                        item {
                            Text(
                                text = "By ${content.post.authorName.ifBlank { "Alumnus" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        item {
                            Text(
                                text = content.post.body,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = viewModel::toggleUpvote) {
                                    Text(
                                        text = if (content.post.hasUpvoted(content.myUid)) {
                                            "Upvoted ${content.post.score}"
                                        } else {
                                            "Upvote ${content.post.score}"
                                        }
                                    )
                                }
                                TextButton(onClick = { reportOpen = true }) {
                                    Text(text = "Report")
                                }
                            }
                        }

                        item {
                            Text(
                                text = "Comments (${content.post.commentCount})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        items(content.comments, key = { it.id }) { comment ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = comment.authorName.ifBlank { "Student" },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = comment.body,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = formatRelativeTime(comment.createdAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (comment.authorId == content.myUid) {
                                            TextButton(
                                                onClick = { viewModel.deleteComment(comment) }
                                            ) {
                                                Text(text = "Delete")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = state.draft,
                                    onValueChange = viewModel::onDraftChange,
                                    label = { Text(text = "Add a comment") },
                                    supportingText = { Text(text = "${state.draft.length}/500") },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 2
                                )
                                Button(
                                    onClick = viewModel::addComment,
                                    enabled = state.draft.isNotBlank() && !state.isBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(text = if (state.isBusy) "Posting..." else "Comment")
                                }
                            }
                        }

                        state.error?.let { error ->
                            item {
                                Text(
                                    text = error,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (reportOpen) {
        ReportDialog(
            title = "Report career post",
            onDismiss = { reportOpen = false },
            onSubmit = { reason, details ->
                viewModel.report(reason, details)
                reportOpen = false
            }
        )
    }
}

// --------------------------------------------------------------- compose

data class CreateCareerUiState(
    val title: String = "",
    val body: String = "",
    val kind: CareerKind = CareerKind.Advice,
    val isSaving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false
)

@HiltViewModel
class CreateCareerPostViewModel @Inject constructor(
    private val careerRepository: CareerRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateCareerUiState())
    val uiState: StateFlow<CreateCareerUiState> = _uiState.asStateFlow()

    fun onTitleChange(value: String) {
        if (value.length > CareerRepository.MAX_TITLE) return
        _uiState.update { it.copy(title = value, error = null) }
    }

    fun onBodyChange(value: String) {
        if (value.length > CareerRepository.MAX_BODY) return
        _uiState.update { it.copy(body = value, error = null) }
    }

    fun onKindChange(value: CareerKind) {
        _uiState.update { it.copy(kind = value) }
    }

    fun save() {
        val state = _uiState.value
        if (state.isSaving) return

        _uiState.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            try {
                careerRepository.create(state.title, state.body, state.kind)
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "We couldn't publish your post."
                    )
                }
            }
        }
    }
}

@Composable
fun CreateCareerPostScreen(
    onBack: () -> Unit,
    onPosted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateCareerPostViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var kindMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.saved) {
        if (state.saved) onPosted()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Career post", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                label = { Text(text = "Title") },
                supportingText = { Text(text = "${state.title.length}/120") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Box {
                OutlinedButton(onClick = { kindMenuOpen = true }) {
                    Text(text = state.kind.label)
                }
                DropdownMenu(
                    expanded = kindMenuOpen,
                    onDismissRequest = { kindMenuOpen = false }
                ) {
                    CareerKind.entries.forEach { kind ->
                        DropdownMenuItem(
                            text = { Text(text = kind.label) },
                            onClick = {
                                viewModel.onKindChange(kind)
                                kindMenuOpen = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.body,
                onValueChange = viewModel::onBodyChange,
                label = { Text(text = "Post") },
                supportingText = { Text(text = "${state.body.length}/2000") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                minLines = 8
            )

            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Button(
                onClick = viewModel::save,
                enabled = !state.isSaving &&
                    state.title.isNotBlank() &&
                    state.body.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = if (state.isSaving) "Publishing..." else "Publish")
            }
        }
    }
}
