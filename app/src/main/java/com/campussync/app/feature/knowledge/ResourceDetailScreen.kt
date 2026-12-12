package com.campussync.app.feature.knowledge

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ReportDialog
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.ReportReason
import com.campussync.app.data.model.ReportTarget
import com.campussync.app.data.model.StudyResource
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ResourceDetailContent(
    val resource: StudyResource,
    val profile: UserProfile,
    val myRating: Int,
    val bookmarked: Boolean
) {
    val isAuthor: Boolean get() = resource.authorId.isNotEmpty() && resource.authorId == profile.uid
    val upvoted: Boolean get() = resource.isUpvotedBy(profile.uid)
}

@HiltViewModel
class ResourceDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val resourceRepository: ResourceRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val resourceId: String =
        savedStateHandle.get<String>(Routes.ResourceIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<ResourceDetailContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<ResourceDetailContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private var profile: UserProfile? = null

    init {
        load()
    }

    fun load() {
        if (resourceId.isBlank()) {
            _uiState.value = UiState.Error("This resource link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening resources.")
                profile = loaded
                fetch(takesLoading = true)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this resource."
                )
            }
        }
    }

    fun upvote() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return

        _busy.value = true
        viewModelScope.launch {
            try {
                resourceRepository.setUpvoted(content.resource.id, !content.upvoted)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your upvote."
            } finally {
                _busy.value = false
            }
        }
    }

    fun rate(value: Int) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return

        _busy.value = true
        viewModelScope.launch {
            try {
                resourceRepository.setRating(content.resource.id, value)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your rating."
            } finally {
                _busy.value = false
            }
        }
    }

    fun toggleBookmark() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return

        _busy.value = true
        viewModelScope.launch {
            try {
                resourceRepository.setBookmarked(content.resource, !content.bookmarked)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update your bookmarks."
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
                resourceRepository.deleteResource(resourceId)
                _deleted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this resource."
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
                    target = ReportTarget.Resource,
                    targetId = content.resource.id,
                    reportedUserId = content.resource.authorId,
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

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun fetch(takesLoading: Boolean) {
        val currentProfile = profile ?: return
        if (takesLoading) _uiState.value = UiState.Loading

        try {
            val resource = resourceRepository.getResource(resourceId)
                ?: throw AppException("This resource is no longer available.")
            val myRating = resourceRepository.getMyRating(resourceId) ?: 0
            val bookmarked = resourceRepository.isBookmarked(resourceId)

            _uiState.value = UiState.Success(
                ResourceDetailContent(
                    resource = resource,
                    profile = currentProfile,
                    myRating = myRating,
                    bookmarked = bookmarked
                )
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (takesLoading) {
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this resource."
                )
            } else {
                _message.value = error.message ?: "We couldn't refresh this resource."
            }
        }
    }
}

@Composable
fun ResourceDetailScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ResourceDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var reportOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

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
                title = (state as? UiState.Success)?.data?.resource?.type?.label.orEmpty()
                    .ifBlank { "Resource" },
                onBack = onBack
            )

            when (val detailState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading this resource..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = detailState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> {
                    val content = detailState.data
                    val resource = content.resource

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "title") {
                            Text(
                                text = resource.title.ifBlank { "Untitled resource" },
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }

                        item(key = "chips") {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TagChip(text = resource.subject.ifBlank { "General" })
                                TagChip(text = "Sem ${resource.semester}")
                                TagChip(text = resource.linkKind.label)
                                if (resource.examYear != null) {
                                    TagChip(
                                        text = "${resource.examYear}" +
                                            (resource.examType?.let { " · ${it.label}" } ?: "")
                                    )
                                }
                            }
                        }

                        item(key = "meta") {
                            Text(
                                text = "${resource.authorName.ifBlank { "Student" }} · " +
                                    formatRelativeTime(resource.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (resource.department.isNotBlank()) {
                                Text(
                                    text = resource.department,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (resource.description.isNotBlank()) {
                            item(key = "description") {
                                Text(
                                    text = resource.description,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        if (resource.tags.isNotEmpty()) {
                            item(key = "tags") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    resource.tags.take(5).forEach { tag ->
                                        TagChip(text = tag)
                                    }
                                }
                            }
                        }

                        item(key = "stats") {
                            Text(
                                text = "${resource.score} upvotes · " +
                                    "${ratingLabel(resource)} · " +
                                    "${resource.bookmarkCount} bookmarks",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        item(key = "link") {
                            OutlinedButton(
                                onClick = {
                                    // Opening a link earns nothing: only an
                                    // upvote pays karma, so a modified client
                                    // cannot farm "downloads".
                                    val opened = runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse(resource.linkUrl)
                                            )
                                        )
                                    }.isSuccess

                                    if (!opened) {
                                        viewModel.showMessage(
                                            "No browser is available for this link."
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "Open link")
                            }
                        }

                        item(key = "divider") {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }

                        item(key = "actions") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = viewModel::upvote,
                                        enabled = !busy
                                    ) {
                                        Text(
                                            text = if (content.upvoted) {
                                                "Upvoted"
                                            } else {
                                                "Upvote"
                                            }
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = viewModel::toggleBookmark,
                                        enabled = !busy
                                    ) {
                                        Text(
                                            text = if (content.bookmarked) {
                                                "Saved"
                                            } else {
                                                "Bookmark"
                                            }
                                        )
                                    }
                                }

                                Text(
                                    text = "Your rating",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row {
                                    (1..5).forEach { star ->
                                        IconButton(
                                            onClick = { viewModel.rate(star) },
                                            enabled = !busy
                                        ) {
                                            Icon(
                                                imageVector = if (star <= content.myRating) {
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
                            }
                        }

                        item(key = "footer") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { reportOpen = true }) {
                                    Text(text = "Report")
                                }
                                if (content.isAuthor) {
                                    TextButton(
                                        onClick = { confirmDelete = true },
                                        enabled = !busy
                                    ) {
                                        Text(text = "Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (reportOpen) {
        ReportDialog(
            title = "Report resource",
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
            title = { Text(text = "Delete this upload?") },
            text = { Text(text = "It will disappear for everyone in your college.") },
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
}
