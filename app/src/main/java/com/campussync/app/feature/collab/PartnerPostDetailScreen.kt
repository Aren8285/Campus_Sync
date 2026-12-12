package com.campussync.app.feature.collab

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.PartnerPost
import com.campussync.app.data.model.PartnerPostStatus
import com.campussync.app.data.model.PartnerRequest
import com.campussync.app.data.model.PartnerRequestStatus
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ChatRepository
import com.campussync.app.domain.repository.PartnerRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PartnerDetailContent(
    val post: PartnerPost,
    val isAuthor: Boolean,
    val requests: List<PartnerRequest>,
    val myRequest: PartnerRequest?,
    val busy: Boolean = false
)

@HiltViewModel
class PartnerPostDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val partnerRepository: PartnerRepository,
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val postId: String = savedStateHandle.get<String>(Routes.PartnerPostArg).orEmpty()
    private var profile: UserProfile? = null

    private val _uiState = MutableStateFlow<UiState<PartnerDetailContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<PartnerDetailContent>> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    private val _chatId = MutableStateFlow<String?>(null)
    val chatId: StateFlow<String?> = _chatId.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                _uiState.value = UiState.Success(fetchContent())
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this post."
                )
            }
        }
    }

    fun refresh() {
        if (_uiState.value is UiState.Success) load()
    }

    fun join(message: String) = mutate {
        val post = currentPost() ?: return@mutate
        val me = profile ?: throw AppException("Finish your profile first.")
        partnerRepository.requestToJoin(post, me, message)
    }

    fun respond(requesterId: String, accept: Boolean) = mutate {
        partnerRepository.respond(postId, requesterId, accept)
    }

    fun withdraw() = mutate {
        partnerRepository.withdraw(postId)
    }

    fun setClosed(closed: Boolean) = mutate {
        partnerRepository.setStatus(postId, !closed)
    }

    fun delete() {
        viewModelScope.launch {
            try {
                partnerRepository.deletePost(postId)
                _deleted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this post."
            }
        }
    }

    /** Reuses the normal direct-message flow after an accepted request. */
    fun messageStudent(uid: String) {
        viewModelScope.launch {
            try {
                val other = userRepository.getUser(uid)
                    ?: throw AppException("This student could not be found.")
                _chatId.value = chatRepository.openDirectChat(other)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't start a conversation."
            }
        }
    }

    fun consumeChatId() {
        _chatId.value = null
    }

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun fetchContent(): PartnerDetailContent {
        val account = authRepository.currentUser()
            ?: throw AppException("You're signed out. Please log in again.")
        profile = userRepository.getUser(account.uid)
            ?: throw AppException("Finish your profile before opening Collab.")

        val post = partnerRepository.getPost(postId)
            ?: throw AppException("This post is no longer available.")
        val isAuthor = post.authorId == account.uid

        return PartnerDetailContent(
            post = post,
            isAuthor = isAuthor,
            requests = if (isAuthor) partnerRepository.getRequests(postId) else emptyList(),
            myRequest = if (isAuthor) null else partnerRepository.getMyRequest(postId)
        )
    }

    private fun currentPost(): PartnerPost? =
        (_uiState.value as? UiState.Success)?.data?.post

    private fun mutate(action: suspend () -> Unit) {
        val current = (_uiState.value as? UiState.Success)?.data ?: return
        if (current.busy) return

        _uiState.value = UiState.Success(current.copy(busy = true))

        viewModelScope.launch {
            try {
                action()
                _uiState.value = UiState.Success(fetchContent())
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "Something went wrong."
                _uiState.value = UiState.Success(current)
            }
        }
    }
}

@Composable
fun PartnerPostDetailScreen(
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenChat: (String, String) -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PartnerPostDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val chatId by viewModel.chatId.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(deleted) {
        if (deleted) onDeleted()
    }

    LaunchedEffect(chatId) {
        val id = chatId
        val post = (state as? UiState.Success)?.data?.post
        if (id != null && post != null) {
            viewModel.consumeChatId()
            onOpenChat(id, "About: ${post.title}")
        }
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
            ScreenHeader(title = "Partner request", onBack = onBack)

            when (val detailState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading request..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = detailState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Nothing here."
                )

                is UiState.Success -> DetailBody(
                    content = detailState.data,
                    onOpenProfile = onOpenProfile,
                    onJoin = viewModel::join,
                    onRespond = viewModel::respond,
                    onWithdraw = viewModel::withdraw,
                    onToggleClosed = viewModel::setClosed,
                    onDelete = viewModel::delete,
                    onMessage = viewModel::messageStudent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DetailBody(
    content: PartnerDetailContent,
    onOpenProfile: (String) -> Unit,
    onJoin: (String) -> Unit,
    onRespond: (String, Boolean) -> Unit,
    onWithdraw: () -> Unit,
    onToggleClosed: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val post = content.post
    var joinOpen by rememberSaveable { mutableStateOf(false) }
    var deleteOpen by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = post.title.ifBlank { "Partner request" },
            style = MaterialTheme.typography.headlineSmall
        )

        Row(
            modifier = Modifier.clickable { onOpenProfile(post.authorId) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = post.authorName.ifBlank { "Student" },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "@${post.authorUsername.ifBlank { "student" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TagChip(text = post.kind.label)
            TagChip(text = post.subject.ifBlank { "General" })
            TagChip(text = post.status.label)
            post.teamSize?.let { TagChip(text = "Team of $it") }
        }

        if (post.description.isNotBlank()) {
            Text(text = post.description, style = MaterialTheme.typography.bodyMedium)
        }

        if (post.skillsNeeded.isNotEmpty()) {
            Text(
                text = "Skills needed: ${post.skillsNeeded.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (post.availability.isNotBlank()) {
            Text(
                text = "Availability: ${post.availability}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(
            text = "${post.requestCount} requests",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (content.isAuthor) {
            Text(text = "Requests", style = MaterialTheme.typography.titleMedium)

            if (content.requests.isEmpty()) {
                Text(
                    text = "No requests yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            content.requests.forEach { request ->
                RequestCard(
                    request = request,
                    busy = content.busy,
                    onOpenProfile = onOpenProfile,
                    onRespond = onRespond,
                    onMessage = onMessage
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onToggleClosed(post.status == PartnerPostStatus.Open)
                    },
                    enabled = !content.busy
                ) {
                    Text(
                        text = if (post.status == PartnerPostStatus.Open) {
                            "Close post"
                        } else {
                            "Reopen post"
                        }
                    )
                }
                OutlinedButton(
                    onClick = { deleteOpen = true },
                    enabled = !content.busy
                ) {
                    Text(text = "Delete")
                }
            }
        } else {
            when (val mine = content.myRequest) {
                null -> {
                    if (post.status == PartnerPostStatus.Open) {
                        Button(
                            onClick = { joinOpen = true },
                            enabled = !content.busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Request to join")
                        }
                    } else {
                        Text(
                            text = "This post is closed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    Text(
                        text = when (mine.status) {
                            PartnerRequestStatus.Pending ->
                                "Your request is waiting for the author."
                            PartnerRequestStatus.Accepted ->
                                "Your request was accepted."
                            PartnerRequestStatus.Declined ->
                                "The author declined your request."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TagChip(text = mine.status.label)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (mine.status == PartnerRequestStatus.Accepted) {
                            Button(
                                onClick = { onMessage(post.authorId) },
                                enabled = !content.busy
                            ) {
                                Text(text = "Message")
                            }
                        }
                        if (mine.status == PartnerRequestStatus.Pending) {
                            OutlinedButton(
                                onClick = onWithdraw,
                                enabled = !content.busy
                            ) {
                                Text(text = "Withdraw request")
                            }
                        }
                    }
                }
            }
        }
    }

    if (joinOpen) {
        JoinDialog(
            busy = content.busy,
            onDismiss = { joinOpen = false },
            onSend = { text ->
                joinOpen = false
                onJoin(text)
            }
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(text = "Delete this post?") },
            text = { Text(text = "Its requests go away with it. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteOpen = false
                        onDelete()
                    }
                ) {
                    Text(text = "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }
}

@Composable
private fun RequestCard(
    request: PartnerRequest,
    busy: Boolean,
    onOpenProfile: (String) -> Unit,
    onRespond: (String, Boolean) -> Unit,
    onMessage: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.clickable { onOpenProfile(request.uid) },
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = request.name.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "@${request.username.ifBlank { "student" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (request.message.isNotBlank()) {
                Text(text = request.message, style = MaterialTheme.typography.bodySmall)
            }

            when (request.status) {
                PartnerRequestStatus.Pending -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onRespond(request.uid, true) },
                        enabled = !busy
                    ) {
                        Text(text = "Accept")
                    }
                    OutlinedButton(
                        onClick = { onRespond(request.uid, false) },
                        enabled = !busy
                    ) {
                        Text(text = "Decline")
                    }
                }

                PartnerRequestStatus.Accepted -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TagChip(text = request.status.label)
                    OutlinedButton(onClick = { onMessage(request.uid) }) {
                        Text(text = "Message")
                    }
                }

                PartnerRequestStatus.Declined -> TagChip(text = request.status.label)
            }
        }
    }
}

@Composable
private fun JoinDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSend: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Request to join") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it.take(PartnerRepository.MAX_MESSAGE)
                },
                label = { Text(text = "Message to the author") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSend(text) },
                enabled = !busy && text.isNotBlank()
            ) {
                Text(text = "Send")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}
