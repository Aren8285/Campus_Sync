package com.campussync.app.feature.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.DropdownField
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.TutorProfile
import com.campussync.app.data.model.TutorRequestDraft
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ChatRepository
import com.campussync.app.domain.repository.TutorRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TutorDetailContent(
    val tutor: TutorProfile,
    val profile: UserProfile
) {
    val isMe: Boolean get() = tutor.id == profile.uid
}

@HiltViewModel
class TutorDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val tutorRepository: TutorRepository,
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val tutorUid: String = savedStateHandle.get<String>(Routes.TutorUidArg).orEmpty()

    private val _uiState = MutableStateFlow<UiState<TutorDetailContent>>(UiState.Loading)
    val uiState: StateFlow<UiState<TutorDetailContent>> = _uiState.asStateFlow()

    private val _subject = MutableStateFlow("")
    val subject: StateFlow<String> = _subject.asStateFlow()

    private val _message = MutableStateFlow("")
    val message: StateFlow<String> = _message.asStateFlow()

    private val _preferredTime = MutableStateFlow("")
    val preferredTime: StateFlow<String> = _preferredTime.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _openChatId = MutableStateFlow<String?>(null)
    val openChatId: StateFlow<String?> = _openChatId.asStateFlow()

    private var profile: UserProfile? = null

    init {
        load()
    }

    fun load() {
        if (tutorUid.isBlank()) {
            _uiState.value = UiState.Error("This tutor link is invalid.")
            return
        }

        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before opening tutors.")
                profile = loaded

                val tutor = tutorRepository.getTutor(tutorUid)
                    ?: throw AppException("This tutor is no longer available.")

                if (_subject.value.isBlank()) {
                    _subject.value = tutor.subjects.firstOrNull().orEmpty()
                }

                _uiState.value = UiState.Success(
                    TutorDetailContent(tutor = tutor, profile = loaded)
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't load this tutor."
                )
            }
        }
    }

    fun setSubject(value: String) {
        _subject.value = value
    }

    fun onMessageChange(value: String) {
        if (value.length > TutorRepository.MAX_MESSAGE) return
        _message.value = value
    }

    fun onPreferredTimeChange(value: String) {
        if (value.length > TutorRepository.MAX_PREFERRED_TIME) return
        _preferredTime.value = value
    }

    fun requestSession() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        val currentProfile = profile ?: return
        if (_isSending.value) return

        _isSending.value = true

        viewModelScope.launch {
            try {
                tutorRepository.requestSession(
                    tutor = content.tutor,
                    student = currentProfile,
                    draft = TutorRequestDraft(
                        subject = _subject.value,
                        message = _message.value,
                        preferredTime = _preferredTime.value
                    )
                )
                _message.value = ""
                _preferredTime.value = ""
                _notice.value = "Request sent. You'll hear back from the tutor."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _notice.value = error.message ?: "We couldn't send this request."
            } finally {
                _isSending.value = false
            }
        }
    }

    fun messageTutor() {
        val content = (_uiState.value as? UiState.Success)?.data ?: return
        if (_isSending.value) return

        _isSending.value = true

        viewModelScope.launch {
            try {
                val other = userRepository.getUser(content.tutor.id)
                    ?: throw AppException("This tutor could not be found.")
                val chatId = chatRepository.openDirectChat(other)
                _openChatId.value = chatId
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _notice.value = error.message ?: "We couldn't start this chat."
            } finally {
                _isSending.value = false
            }
        }
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun clearOpenChat() {
        _openChatId.value = null
    }
}

@Composable
fun TutorDetailScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TutorDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val subject by viewModel.subject.collectAsStateWithLifecycle()
    val requestMessage by viewModel.message.collectAsStateWithLifecycle()
    val preferredTime by viewModel.preferredTime.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val openChatId by viewModel.openChatId.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(notice) {
        val pending = notice
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(openChatId) {
        val chatId = openChatId
        if (chatId != null) {
            viewModel.clearOpenChat()
            onOpenChat(chatId)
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
            ScreenHeader(title = "Tutor", onBack = onBack)

            when (val detailState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading this tutor..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = detailState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> {
                    val content = detailState.data
                    val tutor = content.tutor

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = tutor.name.ifBlank { "Student tutor" },
                            style = MaterialTheme.typography.headlineSmall
                        )

                        Text(
                            text = "@${tutor.username.ifBlank { "student" }} · " +
                                tutor.mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tutor.subjects.forEach { item ->
                                TagChip(text = item)
                            }
                        }

                        Text(
                            text = tutorRating(tutor),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (tutor.bio.isNotBlank()) {
                            Text(text = tutor.bio, style = MaterialTheme.typography.bodyMedium)
                        }

                        if (tutor.availability.isNotBlank()) {
                            Text(
                                text = "Availability: ${tutor.availability}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        if (content.isMe) {
                            Text(
                                text = "This is your tutor profile.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            OutlinedButton(
                                onClick = viewModel::messageTutor,
                                enabled = !isSending,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "Message tutor")
                            }

                            if (tutor.active) {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Request a session",
                                            style = MaterialTheme.typography.titleSmall
                                        )

                                        if (tutor.subjects.isEmpty()) {
                                            OutlinedTextField(
                                                value = subject,
                                                onValueChange = viewModel::setSubject,
                                                label = { Text(text = "Subject") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            DropdownField(
                                                label = "Subject",
                                                placeholder = "Pick a subject",
                                                options = tutor.subjects,
                                                selected = subject.takeIf { it.isNotBlank() },
                                                optionLabel = { it },
                                                onSelected = viewModel::setSubject
                                            )
                                        }

                                        OutlinedTextField(
                                            value = requestMessage,
                                            onValueChange = viewModel::onMessageChange,
                                            label = { Text(text = "Message (optional)") },
                                            supportingText = {
                                                Text(text = "${requestMessage.length}/300")
                                            },
                                            minLines = 2,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        OutlinedTextField(
                                            value = preferredTime,
                                            onValueChange = viewModel::onPreferredTimeChange,
                                            label = { Text(text = "Preferred time") },
                                            placeholder = { Text(text = "Saturday evening") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Button(
                                            onClick = viewModel::requestSession,
                                            enabled = subject.isNotBlank() && !isSending,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (isSending) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text(text = "Send request")
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "This tutor is not taking requests right now.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
