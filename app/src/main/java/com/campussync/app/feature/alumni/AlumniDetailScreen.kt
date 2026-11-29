package com.campussync.app.feature.alumni

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.BadgeChips
import com.campussync.app.core.ui.components.EmptyView
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.TagChip
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AlumniProfile
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AlumniRepository
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ChatRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlumniDetailContent(
    val profile: AlumniProfile,
    val myRole: String,
    val badges: List<String> = emptyList()
)

data class AlumniDetailUiState(
    val content: UiState<AlumniDetailContent> = UiState.Loading,
    val chatId: String? = null,
    val isBusy: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

@HiltViewModel
class AlumniDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val alumniRepository: AlumniRepository,
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val uid: String = savedStateHandle.get<String>("uid").orEmpty()

    private val _uiState = MutableStateFlow(AlumniDetailUiState())
    val uiState: StateFlow<AlumniDetailUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        val myUid = authRepository.currentUser()?.uid
        if (myUid == null || uid.isBlank()) {
            _uiState.update {
                it.copy(content = UiState.Error("This alumni profile could not be found."))
            }
            return
        }

        _uiState.update { it.copy(content = UiState.Loading) }

        viewModelScope.launch {
            try {
                val profile = alumniRepository.getProfile(uid)
                if (profile == null) {
                    _uiState.update { it.copy(content = UiState.Empty) }
                    return@launch
                }

                val me: UserProfile? = userRepository.getUser(myUid)
                val ownerProfile: UserProfile? = userRepository.getUser(uid)
                _uiState.update {
                    it.copy(
                        content = UiState.Success(
                            AlumniDetailContent(
                                profile = profile,
                                myRole = me?.role.orEmpty(),
                                badges = ownerProfile?.badges.orEmpty()
                            )
                        )
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        content = UiState.Error(
                            error.message ?: "We couldn't load this alumni profile."
                        )
                    )
                }
            }
        }
    }

    fun message() {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return
        if (_uiState.value.isBusy) return

        _uiState.update { it.copy(isBusy = true, error = null) }

        viewModelScope.launch {
            try {
                val other = userRepository.getUser(content.profile.uid)
                    ?: throw IllegalStateException("This alumnus could not be found.")
                val chatId = chatRepository.openDirectChat(other)
                _uiState.update { it.copy(isBusy = false, chatId = chatId) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        error = error.message ?: "We couldn't start this conversation."
                    )
                }
            }
        }
    }

    fun requestMentorship(topic: String, message: String) {
        val content = (_uiState.value.content as? UiState.Success)?.data ?: return
        if (_uiState.value.isBusy) return

        _uiState.update { it.copy(isBusy = true, error = null, message = null) }

        viewModelScope.launch {
            try {
                alumniRepository.requestMentorship(content.profile, topic, message)
                _uiState.update {
                    it.copy(isBusy = false, message = "Mentorship request sent.")
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        error = error.message ?: "We couldn't send the request."
                    )
                }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlumniDetailScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlumniDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var requestOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.chatId) {
        val chatId = state.chatId
        if (!chatId.isNullOrBlank()) onOpenChat(chatId)
    }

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
            ScreenHeader(title = "Alumni profile", onBack = onBack)

            when (val contentState = state.content) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Loading profile..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = contentState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> EmptyView(
                    modifier = Modifier.weight(1f),
                    message = "This alumnus hasn't created a profile yet."
                )

                is UiState.Success -> {
                    val content = contentState.data
                    val profile = content.profile

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = profile.name.ifBlank { "Alumnus" },
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = if (profile.username.isBlank()) {
                                "@alumni"
                            } else {
                                "@${profile.username}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        BadgeChips(badges = content.badges)
                        TagChip(text = "Alumni")

                        val position = listOf(profile.jobTitle, profile.company)
                            .filter { it.isNotBlank() }
                            .joinToString(separator = " at ")
                        if (position.isNotBlank()) {
                            Text(text = position, style = MaterialTheme.typography.bodyLarge)
                        }

                        val details = listOf(profile.industry, profile.location)
                            .filter { it.isNotBlank() }
                            .joinToString(separator = " • ")
                        if (details.isNotBlank()) {
                            Text(
                                text = details,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        val study = listOf(
                            profile.department,
                            if (profile.graduationYear > 0) {
                                "Class of ${profile.graduationYear}"
                            } else {
                                ""
                            }
                        ).filter { it.isNotBlank() }.joinToString(separator = " • ")
                        if (study.isNotBlank()) {
                            Text(text = study, style = MaterialTheme.typography.bodyMedium)
                        }

                        if (profile.bio.isNotBlank()) {
                            Text(text = profile.bio, style = MaterialTheme.typography.bodyMedium)
                        }

                        if (profile.expertise.isNotEmpty()) {
                            Text(
                                text = "Expertise",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                profile.expertise.forEach { skill -> TagChip(text = skill) }
                            }
                        }

                        if (profile.linkedinUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse(profile.linkedinUrl)
                                            )
                                        )
                                    } catch (_: ActivityNotFoundException) {
                                        // No browser installed.
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "Open LinkedIn")
                            }
                        }

                        Button(
                            onClick = viewModel::message,
                            enabled = !state.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Message")
                        }

                        if (profile.openToMentor && content.myRole == "student") {
                            OutlinedButton(
                                onClick = { requestOpen = true },
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "Request mentorship")
                            }
                        }

                        state.error?.let { error ->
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

    if (requestOpen) {
        MentorshipRequestDialog(
            onDismiss = { requestOpen = false },
            onSubmit = { topic, message ->
                viewModel.requestMentorship(topic, message)
                requestOpen = false
            }
        )
    }
}

@Composable
private fun MentorshipRequestDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit
) {
    var topic by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Request mentorship") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = topic,
                    onValueChange = { if (it.length <= 100) topic = it },
                    label = { Text(text = "Topic") },
                    supportingText = { Text(text = "${topic.length}/100") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { if (it.length <= 500) message = it },
                    label = { Text(text = "What would you like help with?") },
                    supportingText = { Text(text = "${message.length}/500") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(topic, message) },
                enabled = topic.isNotBlank()
            ) {
                Text(text = "Send")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = "Cancel") }
        }
    )
}
