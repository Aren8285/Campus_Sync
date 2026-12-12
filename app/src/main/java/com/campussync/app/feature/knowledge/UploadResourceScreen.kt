package com.campussync.app.feature.knowledge

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.campussync.app.core.ui.components.DropdownField
import com.campussync.app.core.ui.components.ErrorView
import com.campussync.app.core.ui.components.LoadingView
import com.campussync.app.core.ui.components.ScreenHeader
import com.campussync.app.core.ui.components.UiState
import com.campussync.app.data.model.AppException
import com.campussync.app.data.model.ExamType
import com.campussync.app.data.model.ResourceDraft
import com.campussync.app.data.model.ResourceLinkKind
import com.campussync.app.data.model.ResourceType
import com.campussync.app.data.model.UserProfile
import com.campussync.app.domain.repository.AuthRepository
import com.campussync.app.domain.repository.ResourceRepository
import com.campussync.app.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class UploadResourceViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val resourceRepository: ResourceRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<UserProfile>>(UiState.Loading)
    val uiState: StateFlow<UiState<UserProfile>> = _uiState.asStateFlow()

    private val _type = MutableStateFlow(ResourceType.Note)
    val type: StateFlow<ResourceType> = _type.asStateFlow()

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _description = MutableStateFlow("")
    val description: StateFlow<String> = _description.asStateFlow()

    private val _subject = MutableStateFlow("")
    val subject: StateFlow<String> = _subject.asStateFlow()

    private val _department = MutableStateFlow("")
    val department: StateFlow<String> = _department.asStateFlow()

    private val _semester = MutableStateFlow(1)
    val semester: StateFlow<Int> = _semester.asStateFlow()

    private val _linkUrl = MutableStateFlow("")
    val linkUrl: StateFlow<String> = _linkUrl.asStateFlow()

    private val _linkKind = MutableStateFlow(ResourceLinkKind.Pdf)
    val linkKind: StateFlow<ResourceLinkKind> = _linkKind.asStateFlow()

    private val _tags = MutableStateFlow("")
    val tags: StateFlow<String> = _tags.asStateFlow()

    private val _examYear = MutableStateFlow("")
    val examYear: StateFlow<String> = _examYear.asStateFlow()

    private val _examType = MutableStateFlow<ExamType?>(null)
    val examType: StateFlow<ExamType?> = _examType.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _uploaded = MutableStateFlow(false)
    val uploaded: StateFlow<Boolean> = _uploaded.asStateFlow()

    private var profile: UserProfile? = null

    init {
        load()
    }

    fun load() {
        _uiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val account = authRepository.currentUser()
                    ?: throw AppException("You're signed out. Please log in again.")
                val loaded = userRepository.getUser(account.uid)
                    ?: throw AppException("Finish your profile before uploading.")
                profile = loaded
                _uiState.value = UiState.Success(loaded)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _uiState.value = UiState.Error(
                    error.message ?: "We couldn't prepare this form."
                )
            }
        }
    }

    fun setType(value: ResourceType) {
        _type.value = value
    }

    fun onTitleChange(value: String) {
        if (value.length > ResourceRepository.MAX_TITLE) return
        _title.value = value
    }

    fun onDescriptionChange(value: String) {
        if (value.length > ResourceRepository.MAX_DESCRIPTION) return
        _description.value = value
    }

    fun onSubjectChange(value: String) {
        if (value.length > ResourceRepository.MAX_SUBJECT) return
        _subject.value = value
    }

    fun onDepartmentChange(value: String) {
        if (value.length > ResourceRepository.MAX_DEPARTMENT) return
        _department.value = value
    }

    fun setSemester(value: Int) {
        _semester.value = value
    }

    fun onLinkUrlChange(value: String) {
        if (value.length > ResourceRepository.MAX_LINK) return
        _linkUrl.value = value
    }

    fun setLinkKind(value: ResourceLinkKind) {
        _linkKind.value = value
    }

    fun onTagsChange(value: String) {
        if (value.length > 120) return
        _tags.value = value
    }

    fun onExamYearChange(value: String) {
        if (value.length > 4 || value.any { !it.isDigit() }) return
        _examYear.value = value
    }

    fun setExamType(value: ExamType) {
        _examType.value = value
    }

    fun submit() {
        if (_isSubmitting.value) return
        val currentProfile = profile ?: return
        val isPyq = _type.value == ResourceType.Pyq

        val draft = ResourceDraft(
            type = _type.value,
            title = _title.value,
            description = _description.value,
            subject = _subject.value,
            department = _department.value,
            semester = _semester.value,
            linkUrl = _linkUrl.value,
            linkKind = _linkKind.value,
            tags = _tags.value.split(',').map { it.trim() }.filter { it.isNotEmpty() },
            examYear = if (isPyq) _examYear.value.toIntOrNull() else null,
            examType = if (isPyq) _examType.value else null
        )

        if (draft.title.isBlank()) {
            _message.value = "Give this resource a title."
            return
        }
        if (draft.subject.isBlank()) {
            _message.value = "Add the subject."
            return
        }
        if (!draft.linkUrl.trim().startsWith("https://")) {
            _message.value = "Paste a public https:// link."
            return
        }
        if (isPyq && (draft.examYear == null || draft.examType == null)) {
            _message.value = "PYQs need the exam year and exam type."
            return
        }

        _isSubmitting.value = true

        viewModelScope.launch {
            try {
                resourceRepository.createResource(currentProfile, draft)
                _uploaded.value = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _message.value = error.message ?: "We couldn't upload this resource."
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

@Composable
fun UploadResourceScreen(
    onBack: () -> Unit,
    onUploaded: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: UploadResourceViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val type by viewModel.type.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val subject by viewModel.subject.collectAsStateWithLifecycle()
    val department by viewModel.department.collectAsStateWithLifecycle()
    val semester by viewModel.semester.collectAsStateWithLifecycle()
    val linkUrl by viewModel.linkUrl.collectAsStateWithLifecycle()
    val linkKind by viewModel.linkKind.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val examYear by viewModel.examYear.collectAsStateWithLifecycle()
    val examType by viewModel.examType.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val uploaded by viewModel.uploaded.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val pending = message
        if (pending != null) {
            snackbarHostState.showSnackbar(pending)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(uploaded) {
        if (uploaded) onUploaded()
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
            ScreenHeader(title = "Upload", onBack = onBack)

            when (val formState = state) {
                UiState.Loading -> LoadingView(
                    modifier = Modifier.weight(1f),
                    message = "Preparing the upload form..."
                )

                is UiState.Error -> ErrorView(
                    modifier = Modifier.weight(1f),
                    message = formState.message,
                    onRetry = viewModel::load
                )

                UiState.Empty -> Unit

                is UiState.Success -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "What are you sharing?",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResourceType.entries.forEach { entry ->
                            FilterChip(
                                selected = type == entry,
                                onClick = { viewModel.setType(entry) },
                                label = { Text(text = entry.label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = viewModel::onTitleChange,
                        label = { Text(text = "Title") },
                        supportingText = { Text(text = "${title.length}/100") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = viewModel::onDescriptionChange,
                        label = { Text(text = "Description (optional)") },
                        supportingText = { Text(text = "${description.length}/500") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = subject,
                        onValueChange = viewModel::onSubjectChange,
                        label = { Text(text = "Subject") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = department,
                        onValueChange = viewModel::onDepartmentChange,
                        label = { Text(text = "Department (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Semester",
                        placeholder = "Pick a semester",
                        options = ResourceRepository.SEMESTERS.toList(),
                        selected = semester,
                        optionLabel = { "Semester $it" },
                        onSelected = viewModel::setSemester
                    )

                    if (type == ResourceType.Pyq) {
                        OutlinedTextField(
                            value = examYear,
                            onValueChange = viewModel::onExamYearChange,
                            label = { Text(text = "Exam year") },
                            placeholder = { Text(text = "2024") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        DropdownField(
                            label = "Exam type",
                            placeholder = "Pick the exam type",
                            options = ExamType.entries,
                            selected = examType,
                            optionLabel = { it.label },
                            onSelected = viewModel::setExamType
                        )
                    }

                    OutlinedTextField(
                        value = linkUrl,
                        onValueChange = viewModel::onLinkUrlChange,
                        label = { Text(text = "Link") },
                        supportingText = {
                            Text(
                                text = "Upload your file to Google Drive, set it to " +
                                    "\"Anyone with the link\", and paste the link here."
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DropdownField(
                        label = "Link type",
                        placeholder = "Pick a link type",
                        options = ResourceRepository.LINK_KINDS,
                        selected = linkKind,
                        optionLabel = { it.label },
                        onSelected = viewModel::setLinkKind
                    )

                    OutlinedTextField(
                        value = tags,
                        onValueChange = viewModel::onTagsChange,
                        label = { Text(text = "Tags (optional)") },
                        supportingText = { Text(text = "Comma separated, up to 5") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = viewModel::submit,
                        enabled = title.isNotBlank() && subject.isNotBlank() && !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(text = "Upload")
                        }
                    }
                }
            }
        }
    }
}
