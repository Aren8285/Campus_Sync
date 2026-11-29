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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.TutorRequest
import com.campussync.app.data.model.TutorRequestStatus
import com.campussync.app.domain.repository.TutorRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class TutoringSection(val label: String) {
    Sent("Requests I sent"),
    Received("Requests I received")
}

data class MyTutoringContent(
    val section: TutoringSection,
    val sent: List<TutorRequest>,
    val received: List<TutorRequest>
) {
    val items: List<TutorRequest>
        get() = if (section == TutoringSection.Sent) sent else received
}

@HiltViewModel
class MyTutoringViewModel @Inject constructor(
    private val tutorRepository: TutorRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MyTutoringContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<MyTutoringContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var section = TutoringSection.Sent
    private var sent = emptyList<TutorRequest>()
    private var received = emptyList<TutorRequest>()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                sent = tutorRepository.getSentRequests()
                received = tutorRepository.getReceivedRequests()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your tutoring."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                sent = tutorRepository.getSentRequests()
                received = tutorRepository.getReceivedRequests()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh your tutoring."
            }
        }
    }

    fun select(next: TutoringSection) {
        if (next == section) return
        section = next
        publish()
    }

    fun respond(requestId: String, accept: Boolean) = act {
        tutorRepository.respond(requestId, accept)
        "Request ${if (accept) "accepted" else "declined"}."
    }

    fun complete(requestId: String) = act {
        tutorRepository.completeRequest(requestId)
        "Session marked completed."
    }

    fun cancel(requestId: String) = act {
        tutorRepository.cancelRequest(requestId)
        "Request cancelled."
    }

    fun rate(request: TutorRequest, value: Int, comment: String) {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                val existing = tutorRepository.getReview(request.id)
                if (existing != null) {
                    _message.value = "You already rated this session."
                } else {
                    tutorRepository.rateTutor(request, value, comment)
                    _message.value = "Thanks for the review."
                }
                sent = tutorRepository.getSentRequests()
                received = tutorRepository.getReceivedRequests()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your review."
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun act(block: suspend () -> String) {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                val notice = block()
                sent = tutorRepository.getSentRequests()
                received = tutorRepository.getReceivedRequests()
                publish()
                _message.value = notice
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't update this request."
            } finally {
                _busy.value = false
            }
        }
    }

    private fun publish() {
        _uiState.value = UiState.Success(
            MyTutoringContent(section = section, sent = sent, received = received)
        )
    }
}

@Composable
fun MyTutoringScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyTutoringViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var ratingTarget by remember { mutableStateOf<TutorRequest?>(null) }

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
            ScreenHeader(title = "My tutoring", onBack = onBack)

            when (val tutoringState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading your requests..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = tutoringState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No tutoring requests yet."
                )

                is UiState.Success -> {
                    val content = tutoringState.data

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TutoringSection.entries.forEach { entry ->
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
                            message = if (content.section == TutoringSection.Sent) {
                                "You haven't asked a tutor for help yet."
                            } else {
                                "No student has asked you for a session yet."
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(content.items, key = { it.id }) { request ->
                                RequestCard(
                                    request = request,
                                    section = content.section,
                                    busy = busy,
                                    onRespond = { accept ->
                                        viewModel.respond(request.id, accept)
                                    },
                                    onComplete = { viewModel.complete(request.id) },
                                    onCancel = { viewModel.cancel(request.id) },
                                    onRate = { ratingTarget = request }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val target = ratingTarget
    if (target != null) {
        RateTutorDialog(
            tutorName = target.tutorName.ifBlank { "this tutor" },
            onDismiss = { ratingTarget = null },
            onSubmit = { value, comment ->
                viewModel.rate(target, value, comment)
                ratingTarget = null
            }
        )
    }
}

@Composable
private fun RequestCard(
    request: TutorRequest,
    section: TutoringSection,
    busy: Boolean,
    onRespond: (Boolean) -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    onRate: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (section == TutoringSection.Sent) {
                    request.tutorName.ifBlank { "Tutor" }
                } else {
                    request.studentName.ifBlank { "Student" }
                },
                style = MaterialTheme.typography.titleMedium
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = request.subject.ifBlank { "General" })
                TagChip(text = request.status.label)
            }

            if (request.message.isNotBlank()) {
                Text(
                    text = request.message,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (request.preferredTime.isNotBlank()) {
                Text(
                    text = "Preferred time: ${request.preferredTime}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Updated ${formatRelativeTime(request.updatedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (section == TutoringSection.Received) {
                    if (request.status == TutorRequestStatus.Pending) {
                        TextButton(onClick = { onRespond(true) }, enabled = !busy) {
                            Text(text = "Accept")
                        }
                        TextButton(onClick = { onRespond(false) }, enabled = !busy) {
                            Text(text = "Decline")
                        }
                    }
                    if (request.status == TutorRequestStatus.Accepted) {
                        TextButton(onClick = onComplete, enabled = !busy) {
                            Text(text = "Mark completed")
                        }
                    }
                } else {
                    if (request.status == TutorRequestStatus.Pending ||
                        request.status == TutorRequestStatus.Accepted
                    ) {
                        TextButton(onClick = onCancel, enabled = !busy) {
                            Text(text = "Cancel")
                        }
                    }
                    if (request.status == TutorRequestStatus.Completed) {
                        TextButton(onClick = onRate, enabled = !busy) {
                            Text(text = "Rate tutor")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RateTutorDialog(
    tutorName: String,
    onDismiss: () -> Unit,
    onSubmit: (Int, String) -> Unit
) {
    var rating by remember { mutableStateOf(0) }
    var comment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Rate $tutorName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "How was the session?",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row {
                    (1..5).forEach { star ->
                        IconButton(onClick = { rating = star }) {
                            Icon(
                                imageVector = if (star <= rating) {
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

                OutlinedTextField(
                    value = comment,
                    onValueChange = {
                        if (it.length <= TutorRepository.MAX_COMMENT) comment = it
                    },
                    label = { Text(text = "Comment (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(rating, comment) },
                enabled = rating in 1..5
            ) {
                Text(text = "Send review")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}
