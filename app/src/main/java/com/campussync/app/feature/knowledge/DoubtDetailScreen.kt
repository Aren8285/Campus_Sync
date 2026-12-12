package com.campussync.app.feature.knowledge

import com.campussync.app.core.ui.components.BusyButtonContent
import com.campussync.app.core.ui.components.rememberImagePreparation
import com.campussync.app.core.ui.components.ImageAttachmentField
import com.campussync.app.core.util.isCampusImage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.RemoteImage
import com.campussync.app.core.ui.components.ReportDialog
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.core.util.formatRelativeTime
import com.campussync.app.data.model.AnswerDraft
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.Doubt
import com.campussync.app.data.model.DoubtAnswer
import com.campussync.app.data.model.DoubtStatus
import com.campussync.app.data.model.ReportReason
import com.campussync.app.data.model.ReportTarget
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.DoubtRepository
import com.campussync.app.domain.repository.SafetyRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DoubtDetailContent(
    val doubt: Doubt,
    val answers: List<DoubtAnswer>,
    val profile: UserProfile
) {
    val isAuthor: Boolean get() = profile.uid.isNotEmpty() && doubt.authorId == profile.uid

    val upvoted: Boolean get() = doubt.isUpvotedBy(profile.uid)

    /** Only the asker can accept, and never their own answer. */
    fun canAccept(answer: DoubtAnswer): Boolean =
        isAuthor && !answer.accepted && answer.authorId != profile.uid
}

@HiltViewModel
class DoubtDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val doubtRepository: DoubtRepository,
    private val safetyRepository: SafetyRepository
) : ViewModel() {

    private val doubtId: String = savedStateHandle.get<String>(Routes.DoubtIdArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<DoubtDetailContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<DoubtDetailContent>> = _uiState.asStateFlow()

    private val _answerBody = MutableStateFlow("")
    val answerBody: StateFlow<String> = _answerBody.asStateFlow()

    private val _answerImageOne = MutableStateFlow("")
    val answerImageOne: StateFlow<String> = _answerImageOne.asStateFlow()

    private val _answerImageTwo = MutableStateFlow("")
    val answerImageTwo: StateFlow<String> = _answerImageTwo.asStateFlow()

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
        if (doubtId.isBlank()) {
            _uiState.value = UiState.Error("This doubt link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening Learn.")
                profile = loaded
                fetch(takesLoading = true)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this doubt."
                )
            }
        }
    }

    fun onAnswerBodyChange(value: String) {
        if (value.length > DoubtRepository.MAX_BODY) return
        _answerBody.value = value
    }

    fun onAnswerImageOneChange(value: String) {
        if (value.length > DoubtRepository.MAX_IMAGE_LINK && !isCampusImage(value)) return
        _answerImageOne.value = value
    }

    fun onAnswerImageTwoChange(value: String) {
        if (value.length > DoubtRepository.MAX_IMAGE_LINK && !isCampusImage(value)) return
        _answerImageTwo.value = value
    }

    fun submitAnswer() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        val currentProfile = profile ?: return
        if (_busy.value) return
        if (_answerBody.value.isBlank()) {
            _message.value = "Write your answer first."
            return
        }

        _busy.value = true

        viewModelScope.launch {
            try {
                doubtRepository.addAnswer(
                    doubtId = content.doubt.id,
                    author = currentProfile,
                    draft = AnswerDraft(
                        body = _answerBody.value,
                        imageUrls = listOf(_answerImageOne.value, _answerImageTwo.value)
                    )
                )
                _answerBody.value = ""
                _answerImageOne.value = ""
                _answerImageTwo.value = ""
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't post your answer."
            } finally {
                _busy.value = false
            }
        }
    }

    fun upvoteDoubt() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                doubtRepository.setUpvoted(content.doubt.id, !content.upvoted)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your upvote."
            } finally {
                _busy.value = false
            }
        }
    }

    fun upvoteAnswer(answer: DoubtAnswer) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                doubtRepository.setAnswerUpvoted(
                    doubtId = content.doubt.id,
                    answerId = answer.id,
                    upvoted = !answer.isUpvotedBy(content.profile.uid)
                )
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't save your upvote."
            } finally {
                _busy.value = false
            }
        }
    }

    fun acceptAnswer(answer: DoubtAnswer) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                doubtRepository.acceptAnswer(content.doubt.id, answer.id)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't accept this answer."
            } finally {
                _busy.value = false
            }
        }
    }

    fun deleteDoubt() {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                doubtRepository.deleteDoubt(doubtId)
                _deleted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this doubt."
            } finally {
                _busy.value = false
            }
        }
    }

    fun deleteAnswer(answer: DoubtAnswer) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                doubtRepository.deleteAnswer(content.doubt.id, answer.id)
                fetch(takesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't delete this answer."
            } finally {
                _busy.value = false
            }
        }
    }

    fun reportDoubt(reason: ReportReason, details: String) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                safetyRepository.report(
                    target = ReportTarget.Doubt,
                    targetId = content.doubt.id,
                    reportedUserId = content.doubt.authorId,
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

    fun reportAnswer(answer: DoubtAnswer, reason: ReportReason, details: String) {
        val content = (_uiState.value as? UiState.Success)?.data ?: return

        viewModelScope.launch {
            try {
                safetyRepository.report(
                    target = ReportTarget.DoubtAnswer,
                    targetId = answer.id,
                    reportedUserId = answer.authorId,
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

    fun clearMessage() {
        _message.value = null
    }

    private suspend fun fetch(takesLoading: Boolean) {
        val currentProfile = profile ?: return
        if (takesLoading) _uiState.value = UiState.Loading

        try {
            val doubt = doubtRepository.getDoubt(doubtId)
                ?: throw AppException("This doubt is no longer available.")
            val answers = doubtRepository.getAnswers(doubtId)

            _uiState.value = UiState.Success(
                DoubtDetailContent(
                    doubt = doubt,
                    answers = answers,
                    profile = currentProfile
                )
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (takesLoading) {
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this doubt."
                )
            } else {
                _message.value = error.message ?: "We couldn't refresh this doubt."
            }
        }
    }
}

@Composable
fun DoubtDetailScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DoubtDetailViewModel = hiltViewModel()
) {
    val imagePreparation = rememberImagePreparation()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val answerBody by viewModel.answerBody.collectAsStateWithLifecycle()
    val answerImageOne by viewModel.answerImageOne.collectAsStateWithLifecycle()
    val answerImageTwo by viewModel.answerImageTwo.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var reportDoubtOpen by remember { mutableStateOf(false) }
    var reportAnswerId by remember { mutableStateOf<String?>(null) }
    var confirmDeleteDoubt by remember { mutableStateOf(false) }
    var answerToDelete by remember { mutableStateOf<DoubtAnswer?>(null) }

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
            ScreenHeader(title = "Doubt", onBack = onBack)

            when (val detailState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading this doubt..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = detailState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> {
                    val content = detailState.data
                    val doubt = content.doubt

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "title") {
                            Text(
                                text = doubt.title.ifBlank { "Untitled doubt" },
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }

                        item(key = "chips") {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TagChip(text = doubt.subject.ifBlank { "General" })
                                TagChip(text = "Sem ${doubt.semester}")
                                TagChip(
                                    text = if (doubt.status == DoubtStatus.Solved) {
                                        "Solved"
                                    } else {
                                        "Open"
                                    }
                                )
                            }
                        }

                        item(key = "meta") {
                            Text(
                                text = "${doubt.authorName.ifBlank { "Student" }} · " +
                                    formatRelativeTime(doubt.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (doubt.department.isNotBlank()) {
                                Text(
                                    text = doubt.department,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (doubt.imageUrls.isNotEmpty()) {
                            item(key = "images") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    doubt.imageUrls.take(3).forEach { url ->
                                        RemoteImage(
                                            url = url,
                                            contentDescription = "Doubt image",
                                            maxDimension = 480,
                                            modifier = Modifier.size(96.dp)
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "body") {
                            Text(text = doubt.body, style = MaterialTheme.typography.bodyMedium)
                        }

                        item(key = "doubt-actions") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = viewModel::upvoteDoubt,
                                        enabled = !busy
                                    ) {
                                        Text(
                                            text = if (content.upvoted) {
                                                "Upvoted (${doubt.score})"
                                            } else {
                                                "Upvote (${doubt.score})"
                                            }
                                        )
                                    }
                                    Text(
                                        text = "${doubt.answerCount} answers",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row {
                                    TextButton(onClick = { reportDoubtOpen = true }) {
                                        Text(text = "Report")
                                    }
                                    if (content.isAuthor) {
                                        TextButton(
                                            onClick = { confirmDeleteDoubt = true },
                                            enabled = !busy
                                        ) {
                                            Text(text = "Delete")
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "divider") {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }

                        item(key = "answers-title") {
                            Text(
                                text = "Answers",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        if (content.answers.isEmpty()) {
                            item(key = "no-answers") {
                                Text(
                                    text = "No answers yet. Be the first to help.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        items(content.answers, key = { it.id }) { answer ->
                            AnswerCard(
                                answer = answer,
                                content = content,
                                busy = busy,
                                onUpvote = { viewModel.upvoteAnswer(answer) },
                                onAccept = { viewModel.acceptAnswer(answer) },
                                onDelete = { answerToDelete = answer },
                                onReport = { reportAnswerId = answer.id }
                            )
                        }

                        item(key = "composer") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Write an answer",
                                        style = MaterialTheme.typography.titleSmall
                                    )

                                    OutlinedTextField(
                                        value = answerBody,
                                        onValueChange = viewModel::onAnswerBodyChange,
                                        label = { Text(text = "Your answer") },
                                        supportingText = {
                                            Text(text = "${answerBody.length}/1500")
                                        },
                                        minLines = 3,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    ImageAttachmentField(
                        value = answerImageOne,
                        onValueChange = viewModel::onAnswerImageOneChange,
                        label = "Photo 1 (optional)",
                        preparationState = imagePreparation,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )

                                    ImageAttachmentField(
                        value = answerImageTwo,
                        onValueChange = viewModel::onAnswerImageTwoChange,
                        label = "Photo 2 (optional)",
                        preparationState = imagePreparation,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )

                                    OutlinedButton(
                                        onClick = viewModel::submitAnswer,
                                        enabled = answerBody.isNotBlank() && !busy && !imagePreparation.isPreparing,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        BusyButtonContent(busy, if (busy) "Posting�" else "Post answer")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (reportDoubtOpen) {
        ReportDialog(
            title = "Report doubt",
            onDismiss = { reportDoubtOpen = false },
            onSubmit = { reason, details ->
                viewModel.reportDoubt(reason, details)
                reportDoubtOpen = false
            }
        )
    }

    val targetAnswerId = reportAnswerId
    if (targetAnswerId != null) {
        ReportDialog(
            title = "Report answer",
            onDismiss = { reportAnswerId = null },
            onSubmit = { reason, details ->
                val answer = (state as? UiState.Success)?.data?.answers
                    ?.firstOrNull { it.id == targetAnswerId }
                if (answer != null) {
                    viewModel.reportAnswer(answer, reason, details)
                }
                reportAnswerId = null
            }
        )
    }

    if (confirmDeleteDoubt) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDoubt = false },
            title = { Text(text = "Delete this doubt?") },
            text = { Text(text = "It will disappear for everyone in your college.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteDoubt = false
                        viewModel.deleteDoubt()
                    }
                ) {
                    Text(text = "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDoubt = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }

    val pendingAnswer = answerToDelete
    if (pendingAnswer != null) {
        AlertDialog(
            onDismissRequest = { answerToDelete = null },
            title = { Text(text = "Delete this answer?") },
            text = { Text(text = "The asker will lose this answer.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        answerToDelete = null
                        viewModel.deleteAnswer(pendingAnswer)
                    }
                ) {
                    Text(text = "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { answerToDelete = null }) {
                    Text(text = "Cancel")
                }
            }
        )
    }
}

@Composable
private fun AnswerCard(
    answer: DoubtAnswer,
    content: DoubtDetailContent,
    busy: Boolean,
    onUpvote: () -> Unit,
    onAccept: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit
) {
    val upvoted = answer.isUpvotedBy(content.profile.uid)
    val mine = answer.authorId == content.profile.uid

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (answer.accepted) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Accepted answer",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = answer.authorName.ifBlank { "Student" },
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = " · ${formatRelativeTime(answer.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (answer.accepted) {
                    Text(
                        text = " · Accepted",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(text = answer.body, style = MaterialTheme.typography.bodyMedium)

            if (answer.imageUrls.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    answer.imageUrls.take(2).forEach { url ->
                        RemoteImage(
                            url = url,
                            contentDescription = "Answer image",
                            maxDimension = 480,
                            modifier = Modifier.size(88.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(onClick = onUpvote, enabled = !busy) {
                    Text(
                        text = if (upvoted) {
                            "Upvoted (${answer.score})"
                        } else {
                            "Upvote (${answer.score})"
                        }
                    )
                }

                if (content.canAccept(answer)) {
                    TextButton(onClick = onAccept, enabled = !busy) {
                        Text(text = "Accept")
                    }
                }

                if (mine && !answer.accepted) {
                    TextButton(onClick = onDelete, enabled = !busy) {
                        Text(text = "Delete")
                    }
                }

                if (!mine) {
                    TextButton(onClick = onReport) {
                        Text(text = "Report")
                    }
                }
            }
        }
    }
}
