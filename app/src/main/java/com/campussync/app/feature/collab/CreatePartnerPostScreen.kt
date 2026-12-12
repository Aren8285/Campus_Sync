package com.campussync.app.feature.collab

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.navigation.Routes
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.PartnerDraft
import com.campussync.app.data.model.PartnerKind
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.PartnerRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CreatePartnerPostViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val partnerRepository: PartnerRepository
) : ViewModel() {

    private val _kind = MutableStateFlow(
        PartnerKind.fromWire(savedStateHandle[Routes.PartnerKindArg])
    )
    val kind: StateFlow<PartnerKind> = _kind.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _posted = MutableStateFlow(false)
    val posted: StateFlow<Boolean> = _posted.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun setKind(next: PartnerKind) {
        _kind.value = next
    }

    fun create(
        title: String,
        description: String,
        subject: String,
        skills: String,
        availability: String,
        teamSize: String
    ) {
        if (_busy.value) return
        _busy.value = true

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val profile = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before posting.")

                partnerRepository.createPost(
                    author = profile,
                    draft = PartnerDraft(
                        kind = _kind.value,
                        title = title,
                        description = description,
                        subject = subject,
                        skillsNeeded = skills.split(","),
                        availability = availability,
                        teamSize = teamSize
                    )
                )
                _posted.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't post this request."
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

@Composable
fun CreatePartnerPostScreen(
    onBack: () -> Unit,
    onPosted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreatePartnerPostViewModel = hiltViewModel()
) {
    val kind by viewModel.kind.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val posted by viewModel.posted.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var skills by rememberSaveable { mutableStateOf("") }
    var availability by rememberSaveable { mutableStateOf("") }
    var teamSize by rememberSaveable { mutableStateOf("4") }

    LaunchedEffect(posted) {
        if (posted) onPosted()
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
            ScreenHeader(title = "Post a request", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PartnerKind.entries.forEach { entry ->
                        FilterChip(
                            selected = kind == entry,
                            onClick = { viewModel.setKind(entry) },
                            label = { Text(text = entry.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(PartnerRepository.MAX_TITLE) },
                    label = { Text(text = "Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it.take(PartnerRepository.MAX_SUBJECT) },
                    label = { Text(text = "Subject") },
                    placeholder = { Text(text = "Data Structures, DBMS, UI design") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = {
                        description = it.take(PartnerRepository.MAX_DESCRIPTION)
                    },
                    label = { Text(text = "Description") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = skills,
                    onValueChange = { skills = it },
                    label = { Text(text = "Skills needed") },
                    placeholder = { Text(text = "kotlin, figma, sql (comma separated)") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = availability,
                    onValueChange = {
                        availability = it.take(PartnerRepository.MAX_AVAILABILITY)
                    },
                    label = { Text(text = "Availability") },
                    placeholder = { Text(text = "Weekday evenings, exam weeks") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (kind == PartnerKind.Project) {
                    OutlinedTextField(
                        value = teamSize,
                        onValueChange = { value ->
                            if (value.length <= 1 && value.all { it.isDigit() }) {
                                teamSize = value
                            }
                        },
                        label = { Text(text = "Team size (2-8)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = {
                        viewModel.create(
                            title = title,
                            description = description,
                            subject = subject,
                            skills = skills,
                            availability = availability,
                            teamSize = teamSize
                        )
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = if (busy) "Posting..." else "Post request")
                }
            }
        }
    }
}
