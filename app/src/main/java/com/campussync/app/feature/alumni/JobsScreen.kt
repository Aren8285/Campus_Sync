package com.campussync.app.feature.alumni

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
import com.campussync.app.data.model.JobDraft
import com.campussync.app.data.model.JobPost
import com.campussync.app.data.model.JobType
import com.campussync.app.data.model.ReportReason
import com.campussync.app.data.model.ReportTarget
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.JobCursor
import com.campussync.app.domain.repository.JobRepository
import com.campussync.app.domain.repository.SafetyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class JobsContent(
    val posts: List<JobPost>,
    val type: JobType?,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val myUid: String
)

@HiltViewModel
class JobsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val jobRepository: JobRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<JobsContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<JobsContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var cursor: JobCursor? = null
    private var type: JobType? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val uid = authRepository.currentUser()?.uid.orEmpty()
                val page = jobRepository.getJobs(type, null)
                cursor = page.next
                _uiState.value = UiState.Success(
                    JobsContent(
                        posts = page.posts,
                        type = type,
                        hasMore = page.next != null,
                        isLoadingMore = false,
                        myUid = uid
                    )
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(error.message ?: "We couldn't load jobs.")
            }
        }
    }

    fun setType(next: JobType?) {
        type = next
        load()
    }

    fun loadMore() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (content.isLoadingMore || !content.hasMore) return
        val next = cursor ?: return

        _uiState.value = UiState.Success(content.copy(isLoadingMore = true))

        viewModelScope.launch {
            try {
                val page = jobRepository.getJobs(type, next)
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

    fun close(post: JobPost) = act { jobRepository.close(post.id) }

    fun delete(post: JobPost) = act { jobRepository.delete(post.id) }

    fun report(post: JobPost, reason: ReportReason, details: String) {
        viewModelScope.launch {
            try {
                safetyRepository.report(
                    target = ReportTarget.JobPost,
                    targetId = post.id,
                    reportedUserId = post.authorId,
                    reason = reason,
                    details = details
                )
                _message.value = "Report sent."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't send your report."
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                load()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update this job."
            }
        }
    }
}

@Composable
fun JobsSection(
    canPost: Boolean,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: JobsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var reportTarget by remember { mutableStateOf<JobPost?>(null) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }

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
            if (canPost) {
                Button(
                    onClick = onCreate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(text = "Post a job or internship")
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
                    selected = filter == null,
                    onClick = {
                        filter = null
                        viewModel.setType(null)
                    },
                    label = { Text(text = "All") }
                )
                JobType.entries.forEach { entry ->
                    FilterChip(
                        selected = filter == entry.wireValue,
                        onClick = {
                            filter = entry.wireValue
                            viewModel.setType(entry)
                        },
                        label = { Text(text = entry.label) }
                    )
                }
            }

            when (val jobsState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading jobs..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = jobsState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No open jobs right now."
                )

                is UiState.Success -> {
                    if (jobsState.data.posts.isEmpty()) {
                        EmptyView(
                            modifier = Modifier.weight(1f),
                            message = "No open jobs match this filter."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(jobsState.data.posts, key = { it.id }) { post ->
                                JobCard(
                                    post = post,
                                    isMine = post.authorId == jobsState.data.myUid,
                                    onApply = {
                                        try {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(post.applyUrl))
                                            )
                                        } catch (_: ActivityNotFoundException) {
                                            // No browser installed.
                                        }
                                    },
                                    onClose = { viewModel.close(post) },
                                    onDelete = { viewModel.delete(post) },
                                    onReport = { reportTarget = post }
                                )
                            }

                            if (jobsState.data.hasMore) {
                                item {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (jobsState.data.isLoadingMore) {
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

    val target = reportTarget
    if (target != null) {
        ReportDialog(
            title = "Report job post",
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                viewModel.report(target, reason, details)
                reportTarget = null
            }
        )
    }
}

@Composable
private fun JobCard(
    post: JobPost,
    isMine: Boolean,
    onApply: () -> Unit,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = post.type.label)
                if (post.location.isNotBlank()) TagChip(text = post.location)
            }

            Text(text = post.title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = post.company,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = post.description,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4
            )

            if (post.contactNote.isNotBlank()) {
                Text(
                    text = post.contactNote,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text(
                text = "Posted by ${post.authorName.ifBlank { "a member" }} • " +
                    formatRelativeTime(post.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (post.applyUrl.isNotBlank()) {
                    OutlinedButton(onClick = onApply) {
                        Text(text = "Apply")
                    }
                }
                if (isMine) {
                    TextButton(onClick = onClose) { Text(text = "Close") }
                    TextButton(onClick = onDelete) { Text(text = "Delete") }
                }
                TextButton(onClick = onReport) { Text(text = "Report") }
            }
        }
    }
}

// --------------------------------------------------------------- compose

data class CreateJobUiState(
    val company: String = "",
    val title: String = "",
    val description: String = "",
    val type: JobType = JobType.Internship,
    val location: String = "",
    val applyUrl: String = "",
    val contactNote: String = "",
    val isSaving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false
)

@HiltViewModel
class CreateJobViewModel @Inject constructor(
    private val jobRepository: JobRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateJobUiState())
    val uiState: StateFlow<CreateJobUiState> = _uiState.asStateFlow()

    fun onCompanyChange(value: String) {
        if (value.length > 80) return
        _uiState.update { it.copy(company = value, error = null) }
    }

    fun onTitleChange(value: String) {
        if (value.length > 100) return
        _uiState.update { it.copy(title = value, error = null) }
    }

    fun onDescriptionChange(value: String) {
        if (value.length > JobRepository.MAX_DESCRIPTION) return
        _uiState.update { it.copy(description = value, error = null) }
    }

    fun onTypeChange(value: JobType) {
        _uiState.update { it.copy(type = value) }
    }

    fun onLocationChange(value: String) {
        if (value.length > 80) return
        _uiState.update { it.copy(location = value, error = null) }
    }

    fun onApplyUrlChange(value: String) {
        if (value.length > 200) return
        _uiState.update { it.copy(applyUrl = value, error = null) }
    }

    fun onContactNoteChange(value: String) {
        if (value.length > JobRepository.MAX_CONTACT_NOTE) return
        _uiState.update { it.copy(contactNote = value, error = null) }
    }

    fun save() {
        val state = _uiState.value
        if (state.isSaving) return

        _uiState.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            try {
                jobRepository.create(
                    JobDraft(
                        company = state.company,
                        title = state.title,
                        description = state.description,
                        type = state.type,
                        location = state.location,
                        applyUrl = state.applyUrl,
                        contactNote = state.contactNote
                    )
                )
                _uiState.update { it.copy(isSaving = false, saved = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = error.message ?: "We couldn't publish this job."
                    )
                }
            }
        }
    }
}

@Composable
fun CreateJobScreen(
    onBack: () -> Unit,
    onPosted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateJobViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var typeMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.saved) {
        if (state.saved) onPosted()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = "Post a job", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Everyone in your college sees this. Posts close after 60 days.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = state.company,
                onValueChange = viewModel::onCompanyChange,
                label = { Text(text = "Company") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                label = { Text(text = "Job title") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Box {
                OutlinedButton(onClick = { typeMenuOpen = true }) {
                    Text(text = state.type.label)
                }
                DropdownMenu(
                    expanded = typeMenuOpen,
                    onDismissRequest = { typeMenuOpen = false }
                ) {
                    JobType.entries.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text(text = entry.label) },
                            onClick = {
                                viewModel.onTypeChange(entry)
                                typeMenuOpen = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.location,
                onValueChange = viewModel::onLocationChange,
                label = { Text(text = "Location") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = state.description,
                onValueChange = viewModel::onDescriptionChange,
                label = { Text(text = "Description") },
                supportingText = { Text(text = "${state.description.length}/1500") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 5
            )

            OutlinedTextField(
                value = state.applyUrl,
                onValueChange = viewModel::onApplyUrlChange,
                label = { Text(text = "Application link (optional)") },
                supportingText = { Text(text = "Must start with https://") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = state.contactNote,
                onValueChange = viewModel::onContactNoteChange,
                label = { Text(text = "How to apply or contact (optional)") },
                supportingText = { Text(text = "${state.contactNote.length}/200") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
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
                    state.company.isNotBlank() &&
                    state.title.isNotBlank() &&
                    state.description.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = if (state.isSaving) "Publishing..." else "Publish job")
            }
        }
    }
}
