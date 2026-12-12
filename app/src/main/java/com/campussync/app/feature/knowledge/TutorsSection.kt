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
import com.campussync.app.data.model.TutorProfile
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.TutorCursor
import com.campussync.app.domain.repository.TutorRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TutorsContent(
    val tutors: List<TutorProfile>,
    val subject: String?,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val subjects: List<String>,
    val hasMyProfile: Boolean
)

@HiltViewModel
class TutorsViewModel @Inject constructor(
    private val tutorRepository: TutorRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<TutorsContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<TutorsContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var subject: String? = null
    private var tutors = emptyList<TutorProfile>()
    private var blockedUids: Set<String> = emptySet()
    private var hasMyProfile = false
    private var cursor: TutorCursor? = null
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
                hasMyProfile = tutorRepository.getMyTutorProfile() != null
                val page = tutorRepository.getTutors(subject = subject, cursor = null)
                tutors = page.tutors
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                isLoadingMore = false
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load the tutors."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                blockedUids = safetyRepository.getBlockedUids().toSet()
                hasMyProfile = tutorRepository.getMyTutorProfile() != null
                val page = tutorRepository.getTutors(subject = subject, cursor = null)
                tutors = page.tutors
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh the tutors."
            }
        }
    }

    fun setSubject(next: String?) {
        if (next == subject) return
        subject = next
        load()
    }

    fun loadMore() {
        val currentCursor = cursor ?: return
        if (isLoadingMore) return

        isLoadingMore = true
        publish()

        viewModelScope.launch {
            try {
                val page = tutorRepository.getTutors(
                    subject = subject,
                    cursor = currentCursor
                )
                tutors = tutors + page.tutors
                cursor = page.nextCursor
                hasMore = page.nextCursor != null
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't load more tutors."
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
            TutorsContent(
                tutors = tutors.filter { it.id !in blockedUids },
                subject = subject,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                subjects = tutors
                    .flatMap { it.subjects }
                    .distinct()
                    .sorted()
                    .take(8),
                hasMyProfile = hasMyProfile
            )
        )
    }
}

@Composable
fun TutorsSection(
    onOpenTutor: (String) -> Unit,
    onEditProfile: () -> Unit,
    onOpenTutoring: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TutorsViewModel = hiltViewModel()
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
        when (val tutorsState = state) {
            UiState.Loading -> LoadingView(
                modifier = Modifier.fillMaxSize(),
                message = "Loading tutors..."
            )

            is UiState.Error -> ErrorView(
                modifier = Modifier.fillMaxSize(),
                message = tutorsState.message,
                onRetry = viewModel::load
            )

            UiState.Empty -> EmptyView(
                modifier = Modifier.fillMaxSize(),
                message = "No tutors have signed up yet."
            )

            is UiState.Success -> {
                val content = tutorsState.data

                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = content.subject == null,
                            onClick = { viewModel.setSubject(null) },
                            label = { Text(text = "All subjects") }
                        )

                        if (content.subjects.isNotEmpty()) {
                            MenuChip(
                                label = content.subject ?: "Subject",
                                selected = content.subject != null,
                                options = content.subjects.map { value ->
                                    value to { viewModel.setSubject(value) }
                                },
                                onClear = { viewModel.setSubject(null) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onEditProfile,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (content.hasMyProfile) {
                                    "Edit my tutor profile"
                                } else {
                                    "Become a tutor"
                                }
                            )
                        }

                        OutlinedButton(onClick = onOpenTutoring) {
                            Text(text = "My tutoring")
                        }
                    }

                    if (content.tutors.isEmpty()) {
                        EmptyView(
                            modifier = Modifier.weight(1f),
                            message = "No active tutors in your college yet."
                        )
                        return@Column
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(content.tutors, key = { it.id }) { tutor ->
                            TutorCard(
                                tutor = tutor,
                                onClick = { onOpenTutor(tutor.id) }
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
fun TutorCard(
    tutor: TutorProfile,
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
                text = tutor.name.ifBlank { "Student tutor" },
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "@${tutor.username.ifBlank { "student" }} · ${tutor.mode.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tutor.subjects.take(3).forEach { subject ->
                    TagChip(text = subject)
                }
            }

            Text(
                text = tutorRating(tutor),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** "4.5 ★ (3)" or "No ratings yet". */
fun tutorRating(tutor: TutorProfile): String {
    if (tutor.ratingCount <= 0L) return "No ratings yet"
    val average = String.format(Locale.US, "%.1f", tutor.averageRating)
    return "$average ★ (${tutor.ratingCount}) · ${tutor.sessionsCompleted} sessions"
}
