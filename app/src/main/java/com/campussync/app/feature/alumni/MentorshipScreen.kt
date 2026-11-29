package com.campussync.app.feature.alumni

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import com.campussync.app.data.model.MentorRequest
import com.campussync.app.data.model.MentorRequestStatus
import com.campussync.app.domain.repository.AlumniRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MentorshipList(val label: String) {
    Sent("Sent"),
    Received("Received")
}

data class MentorshipContent(
    val section: MentorshipList,
    val sent: List<MentorRequest>,
    val received: List<MentorRequest>
) {
    val items: List<MentorRequest>
        get() = if (section == MentorshipList.Sent) sent else received
}

@HiltViewModel
class MentorshipViewModel @Inject constructor(
    private val alumniRepository: AlumniRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MentorshipContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<MentorshipContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var section = MentorshipList.Sent
    private var sent = emptyList<MentorRequest>()
    private var received = emptyList<MentorRequest>()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                sent = alumniRepository.getSentRequests()
                received = alumniRepository.getReceivedRequests()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load your mentorship requests."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value !is UiState.Success) return

        viewModelScope.launch {
            try {
                sent = alumniRepository.getSentRequests()
                received = alumniRepository.getReceivedRequests()
                publish()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't refresh your requests."
            }
        }
    }

    fun select(next: MentorshipList) {
        if (next == section) return
        section = next
        publish()
    }

    fun respond(requestId: String, accept: Boolean) = act {
        alumniRepository.respond(requestId, accept)
        "Request ${if (accept) "accepted" else "declined"}."
    }

    fun complete(requestId: String, note: String) = act {
        alumniRepository.complete(requestId, note)
        "Mentorship marked completed."
    }

    fun cancel(requestId: String) = act {
        alumniRepository.cancel(requestId)
        "Request cancelled."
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
                sent = alumniRepository.getSentRequests()
                received = alumniRepository.getReceivedRequests()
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
            MentorshipContent(section = section, sent = sent, received = received)
        )
    }
}

@Composable
fun MyMentorshipScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MentorshipViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var completing by remember { mutableStateOf<MentorRequest?>(null) }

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
            ScreenHeader(title = "My mentorship", onBack = onBack)

            when (val mentorshipState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading requests..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = mentorshipState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "No mentorship requests yet."
                )

                is UiState.Success -> {
                    val content = mentorshipState.data

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MentorshipList.entries.forEach { entry ->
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
                            message = if (content.section == MentorshipList.Sent) {
                                "You haven't asked an alumnus for mentorship yet."
                            } else {
                                "No student has asked you for mentorship yet."
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(content.items, key = { it.id }) { request ->
                                MentorRequestCard(
                                    request = request,
                                    section = content.section,
                                    busy = busy,
                                    onRespond = { accept ->
                                        viewModel.respond(request.id, accept)
                                    },
                                    onComplete = { completing = request },
                                    onCancel = { viewModel.cancel(request.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val target = completing
    if (target != null) {
        SessionNoteDialog(
            onDismiss = { completing = null },
            onSubmit = { note ->
                viewModel.complete(target.id, note)
                completing = null
            }
        )
    }
}

@Composable
private fun MentorRequestCard(
    request: MentorRequest,
    section: MentorshipList,
    busy: Boolean,
    onRespond: (Boolean) -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (section == MentorshipList.Sent) {
                    request.mentorName.ifBlank { "Alumnus" }
                } else {
                    request.studentName.ifBlank { "Student" }
                },
                style = MaterialTheme.typography.titleMedium
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagChip(text = request.topic.ifBlank { "Mentorship" })
                TagChip(text = request.status.label)
            }

            if (request.message.isNotBlank()) {
                Text(text = request.message, style = MaterialTheme.typography.bodyMedium)
            }

            if (request.sessionNote.isNotBlank()) {
                Text(
                    text = "Session note: ${request.sessionNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Updated ${formatRelativeTime(request.updatedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (section == MentorshipList.Received) {
                    if (request.status == MentorRequestStatus.Pending) {
                        TextButton(onClick = { onRespond(true) }, enabled = !busy) {
                            Text(text = "Accept")
                        }
                        TextButton(onClick = { onRespond(false) }, enabled = !busy) {
                            Text(text = "Decline")
                        }
                    }
                    if (request.status == MentorRequestStatus.Accepted) {
                        TextButton(onClick = onComplete, enabled = !busy) {
                            Text(text = "Mark completed")
                        }
                    }
                } else if (
                    request.status == MentorRequestStatus.Pending ||
                    request.status == MentorRequestStatus.Accepted
                ) {
                    TextButton(onClick = onCancel, enabled = !busy) {
                        Text(text = "Cancel")
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionNoteDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Complete mentorship") },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 500) note = it },
                label = { Text(text = "Session note (optional)") },
                supportingText = { Text(text = "${note.length}/500 • Visible to the student") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(note) }) {
                Text(text = "Mark completed")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = "Cancel") }
        }
    )
}
